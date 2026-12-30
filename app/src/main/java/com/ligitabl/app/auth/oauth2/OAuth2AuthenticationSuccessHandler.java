package com.ligitabl.app.auth.oauth2;

import java.io.IOException;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.RememberMeServices;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.stereotype.Component;

import com.ligitabl.app.auth.security.WebUserDetails;
import com.ligitabl.app.usecase.account.googlelink.LinkGoogleError;
import com.ligitabl.app.usecase.account.googlelink.LinkGoogleUseCase;
import com.ligitabl.app.usecase.auth.recordlogin.RecordLoginUseCase;
import com.ligitabl.app.usecase.prediction.ensureregistered.RegisterOnSignIn;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.repo.UserRepo;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@ConditionalOnWebApplication(type = Type.SERVLET)
@RequiredArgsConstructor
@Slf4j
public class OAuth2AuthenticationSuccessHandler extends SimpleUrlAuthenticationSuccessHandler {

    public static final String LINKING_MODE_SESSION_KEY = "OAUTH2_LINKING_MODE";
    public static final String LINKING_USER_ID_SESSION_KEY = "OAUTH2_LINKING_USER_ID";
    public static final String LINKING_FEEDBACK_MESSAGE_SESSION_KEY = "OAUTH2_LINKING_FEEDBACK_MESSAGE";
    public static final String LINKING_FEEDBACK_TYPE_SESSION_KEY = "OAUTH2_LINKING_FEEDBACK_TYPE";

    private final UserRepo userRepo;
    private final LinkGoogleUseCase linkGoogleUseCase;
    private final RecordLoginUseCase recordLoginUseCase;
    private final RegisterOnSignIn registerOnSignIn;
    private final CustomOAuth2UserService customOAuth2UserService;
    // Always-remember variant (no checkbox exists in the redirect flow); resolved by bean name.
    private final RememberMeServices oauth2RememberMeServices;

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException, ServletException {
        if (!(authentication.getPrincipal() instanceof OAuth2User)) {
            throw new IllegalStateException("Unexpected OAuth2 principal type: "
                    + authentication.getPrincipal().getClass());
        }

        HttpSession session = request.getSession(true);
        UUID linkingUserId = linkingUserId(session);
        boolean linkingMode = Boolean.TRUE.equals(session.getAttribute(LINKING_MODE_SESSION_KEY));

        if (linkingMode && linkingUserId != null) {
            handleAccountLinking(request, response, authentication, linkingUserId, session);
        } else {
            handleNormalLogin(request, response, authentication);
        }
    }

    private void handleAccountLinking(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication,
            UUID userId,
            HttpSession session)
            throws IOException {
        OAuth2UserInfo userInfo = oauth2UserInfo(authentication);

        log.info("[LINKING_GOOGLE_ACCOUNT] userId={} googleId={} email={}", userId, userInfo.id(), userInfo.email());

        User existingUser =
                userRepo.findById(userId).orElseThrow(() -> new IllegalStateException("Could not find user to link"));

        if (userInfo.id() == null || userInfo.id().isBlank()) {
            log.warn("[GOOGLE_LINKING_MISSING_ID] userId={}", userId);
            clearLinkingState(session);
            setLinkingFeedback(session, "We could not verify that Google account. Please try again.", "error");
            establishSessionAuthentication(existingUser, session);
            getRedirectStrategy().sendRedirect(request, response, "/profile/connected-accounts");
            return;
        }

        var linked = linkGoogleUseCase.execute(userId, userInfo.id());
        if (linked.isLeft()) {
            clearLinkingState(session);
            setLinkingFeedback(
                    session,
                    switch (linked.getLeft()) {
                        case LinkGoogleError.LinkedToAnotherUser
                        __ -> "That Google account is already linked to another LigiPredictor account.";
                        case LinkGoogleError.UserNotFound
                        __ -> "We could not link that Google account. Please try again.";
                    },
                    "error");
            establishSessionAuthentication(existingUser, session);
            getRedirectStrategy().sendRedirect(request, response, "/profile/connected-accounts");
            return;
        }
        User updatedUser = linked.get();

        clearLinkingState(session);
        session.setAttribute("accountLinkingSuccess", true);

        establishSessionAuthentication(updatedUser, session);
        getRedirectStrategy().sendRedirect(request, response, "/profile/connected-accounts?linked=1");
    }

    private void handleNormalLogin(
            HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException {
        User user = authentication.getPrincipal() instanceof LigitablOAuth2User oauth2User
                ? oauth2User.getUser()
                : customOAuth2UserService.findOrCreateUser(oauth2Attributes(authentication));

        recordLoginUseCase.execute(user.getId());
        registerOnSignIn.execute(user.getId());

        Authentication webAuthentication = establishSessionAuthentication(user, request.getSession(true));
        oauth2RememberMeServices.loginSuccess(request, response, webAuthentication);
        log.info(
                "[OAUTH2_LOGIN_SUCCESS] userId={} email={}",
                user.getId(),
                user.getEmail().value());

        var requestCache = new HttpSessionRequestCache();
        var saved = requestCache.getRequest(request, response);
        String target = saved != null ? saved.getRedirectUrl() : "/my-table";
        if (saved != null) requestCache.removeRequest(request, response);
        getRedirectStrategy().sendRedirect(request, response, target);
    }

    private Authentication establishSessionAuthentication(User user, HttpSession session) {
        var authorities = user.getRoles().stream()
                .map(role ->
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + role.name()))
                .toList();

        WebUserDetails webUserDetails = new WebUserDetails(
                user.getId(),
                user.getPublicId().value(),
                user.getEmail().value(),
                user.getDisplayName(),
                "",
                authorities);

        UsernamePasswordAuthenticationToken webAuthentication =
                new UsernamePasswordAuthenticationToken(webUserDetails, null, authorities);

        SecurityContextHolder.getContext().setAuthentication(webAuthentication);
        session.setAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, SecurityContextHolder.getContext());

        return webAuthentication;
    }

    private OAuth2UserInfo oauth2UserInfo(Authentication authentication) {
        return OAuth2UserInfo.fromGoogle(oauth2Attributes(authentication));
    }

    private java.util.Map<String, Object> oauth2Attributes(Authentication authentication) {
        if (authentication.getPrincipal() instanceof OAuth2User oauth2User) {
            return oauth2User.getAttributes();
        }
        throw new IllegalStateException("Unexpected OAuth2 principal type");
    }

    private UUID linkingUserId(HttpSession session) {
        Object value = session.getAttribute(LINKING_USER_ID_SESSION_KEY);
        if (value instanceof UUID uuid) {
            return uuid;
        }
        if (value instanceof String stringValue && !stringValue.isBlank()) {
            try {
                return UUID.fromString(stringValue);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        return null;
    }

    private void clearLinkingState(HttpSession session) {
        session.removeAttribute(LINKING_MODE_SESSION_KEY);
        session.removeAttribute(LINKING_USER_ID_SESSION_KEY);
    }

    private void setLinkingFeedback(HttpSession session, String message, String type) {
        session.setAttribute(LINKING_FEEDBACK_MESSAGE_SESSION_KEY, message);
        session.setAttribute(LINKING_FEEDBACK_TYPE_SESSION_KEY, type);
    }
}
