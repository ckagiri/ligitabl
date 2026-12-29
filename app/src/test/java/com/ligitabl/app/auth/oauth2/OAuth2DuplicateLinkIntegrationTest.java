package com.ligitabl.app.auth.oauth2;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.web.authentication.RememberMeServices;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

import com.ligitabl.app.testsupport.TestClock;
import com.ligitabl.app.usecase.account.googlelink.LinkGoogleUseCase;
import com.ligitabl.app.usecase.auth.recordlogin.RecordLoginUseCase;
import com.ligitabl.app.usecase.prediction.ensureregistered.RegisterOnSignIn;
import com.ligitabl.model.domain.identity.Email;
import com.ligitabl.model.domain.identity.PublicId;
import com.ligitabl.model.domain.identity.Role;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.repo.UserRepo;

/**
 * Linking a Google account that already belongs to another user restores the original session
 * auth, stores an error message in session, and redirects to the connected-accounts page.
 */
class OAuth2DuplicateLinkIntegrationTest {

    private final UserRepo userRepo = Mockito.mock(UserRepo.class);
    private final CustomOAuth2UserService customOAuth2UserService = Mockito.mock(CustomOAuth2UserService.class);
    private final RememberMeServices rememberMeServices = Mockito.mock(RememberMeServices.class);
    private final RegisterOnSignIn registerOnSignIn = Mockito.mock(RegisterOnSignIn.class);
    private final OAuth2AuthenticationSuccessHandler handler = new OAuth2AuthenticationSuccessHandler(
            userRepo,
            new LinkGoogleUseCase(userRepo, TestClock.FIXED),
            Mockito.mock(RecordLoginUseCase.class),
            registerOnSignIn,
            customOAuth2UserService,
            rememberMeServices);

    private static final String GOOGLE_SUBJECT = "google-subject-xyz";
    private static final UUID CURRENT_USER_ID = UUID.randomUUID();
    private static final UUID OTHER_USER_ID = UUID.randomUUID();

    @Test
    @DisplayName("duplicate Google link: redirects with error message and restores original session user")
    void duplicateLink_restoresSessionAndSetsErrorMessage() throws Exception {
        User currentUser = makeUser(CURRENT_USER_ID, "alice@example.com", "Alice", null);
        User otherUser = makeUser(OTHER_USER_ID, "bob@example.com", "Bob", GOOGLE_SUBJECT);

        when(userRepo.findById(CURRENT_USER_ID)).thenReturn(Optional.of(currentUser));
        when(userRepo.findByGoogleId(GOOGLE_SUBJECT)).thenReturn(Optional.of(otherUser));

        MockHttpSession session = new MockHttpSession();
        session.setAttribute(OAuth2AuthenticationSuccessHandler.LINKING_MODE_SESSION_KEY, true);
        session.setAttribute(OAuth2AuthenticationSuccessHandler.LINKING_USER_ID_SESSION_KEY, CURRENT_USER_ID);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        OAuth2AuthenticationToken oauthToken = makeOAuth2Token(GOOGLE_SUBJECT, "eve@gmail.com");

        handler.onAuthenticationSuccess(request, response, oauthToken);

        assertThat(response.getRedirectedUrl()).isEqualTo("/profile/connected-accounts");

        assertThat(session.getAttribute(OAuth2AuthenticationSuccessHandler.LINKING_FEEDBACK_MESSAGE_SESSION_KEY))
                .isEqualTo("That Google account is already linked to another LigiPredictor account.");
        assertThat(session.getAttribute(OAuth2AuthenticationSuccessHandler.LINKING_FEEDBACK_TYPE_SESSION_KEY))
                .isEqualTo("error");

        // Linking state cleaned up
        assertThat(session.getAttribute(OAuth2AuthenticationSuccessHandler.LINKING_MODE_SESSION_KEY))
                .isNull();
        assertThat(session.getAttribute(OAuth2AuthenticationSuccessHandler.LINKING_USER_ID_SESSION_KEY))
                .isNull();

        // Original user's session auth is restored (not left as OAuth2/anonymous)
        var secCtx = session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(secCtx).isNotNull().isInstanceOf(org.springframework.security.core.context.SecurityContext.class);

        var authentication = ((org.springframework.security.core.context.SecurityContext) secCtx).getAuthentication();
        assertThat(authentication).isInstanceOf(UsernamePasswordAuthenticationToken.class);
        assertThat(authentication.getPrincipal()).isInstanceOf(com.ligitabl.app.auth.security.WebUserDetails.class);

        var restoredUser = (com.ligitabl.app.auth.security.WebUserDetails) authentication.getPrincipal();
        assertThat(restoredUser.getUserId()).isEqualTo(CURRENT_USER_ID);
        assertThat(restoredUser.getEmail()).isEqualTo("alice@example.com");
    }

    @Test
    @DisplayName("duplicate Google link: does not call userRepo.linkGoogle (no data mutation on conflict)")
    void duplicateLink_doesNotMutateUser() throws Exception {
        User currentUser = makeUser(CURRENT_USER_ID, "alice@example.com", "Alice", null);
        User otherUser = makeUser(OTHER_USER_ID, "bob@example.com", "Bob", GOOGLE_SUBJECT);

        when(userRepo.findById(CURRENT_USER_ID)).thenReturn(Optional.of(currentUser));
        when(userRepo.findByGoogleId(GOOGLE_SUBJECT)).thenReturn(Optional.of(otherUser));

        MockHttpSession session = new MockHttpSession();
        session.setAttribute(OAuth2AuthenticationSuccessHandler.LINKING_MODE_SESSION_KEY, true);
        session.setAttribute(OAuth2AuthenticationSuccessHandler.LINKING_USER_ID_SESSION_KEY, CURRENT_USER_ID);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationSuccess(request, response, makeOAuth2Token(GOOGLE_SUBJECT, "eve@gmail.com"));

        Mockito.verify(userRepo, Mockito.never()).linkGoogle(Mockito.any(), Mockito.any(), Mockito.any());
    }

    @Test
    @DisplayName("Google sign-in, new account or old, registers the user for the season")
    void normalLogin_registersTheUser() throws Exception {
        User user = makeUser(CURRENT_USER_ID, "alice@example.com", "Alice", GOOGLE_SUBJECT);
        when(customOAuth2UserService.findOrCreateUser(Mockito.any())).thenReturn(user);

        handler.onAuthenticationSuccess(
                new MockHttpServletRequest(),
                new MockHttpServletResponse(),
                makeOAuth2Token(GOOGLE_SUBJECT, "alice@example.com"));

        Mockito.verify(registerOnSignIn).execute(CURRENT_USER_ID);
    }

    // ---- helpers ----

    private User makeUser(UUID id, String email, String displayName, String googleId) {
        return User.builder()
                .id(id)
                .publicId(PublicId.create("ABCDE23456"))
                .email(Email.create(email))
                .displayName(displayName)
                .roles(Set.of(Role.PLAYER))
                .emailVerified(true)
                .googleId(googleId)
                .build();
    }

    private OAuth2AuthenticationToken makeOAuth2Token(String googleSubject, String email) {
        Map<String, Object> attributes = Map.of(
                "sub", googleSubject,
                "email", email,
                "name", "Eve");
        DefaultOAuth2User oAuth2User =
                new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("ROLE_USER")), attributes, "sub");
        return new OAuth2AuthenticationToken(oAuth2User, List.of(new SimpleGrantedAuthority("ROLE_USER")), "google");
    }
}
