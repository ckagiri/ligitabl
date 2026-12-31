package com.ligitabl.app.web.auth;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.RememberMeServices;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.ligitabl.app.auth.security.WebUserDetails;
import com.ligitabl.app.client.TurnstileClient;
import com.ligitabl.app.client.TurnstileError;
import com.ligitabl.app.client.turnstile.TurnstileVerifyResponse;
import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.usecase.auth.emailverification.VerifyEmailError;
import com.ligitabl.app.usecase.auth.emailverification.VerifyEmailResult;
import com.ligitabl.app.usecase.auth.emailverification.VerifyEmailUseCase;
import com.ligitabl.app.usecase.auth.login.VerifyCredentialsUseCase;
import com.ligitabl.app.usecase.auth.passwordreset.RequestPasswordResetUseCase;
import com.ligitabl.app.usecase.auth.passwordreset.ResetPasswordError;
import com.ligitabl.app.usecase.auth.passwordreset.ResetPasswordUseCase;
import com.ligitabl.app.usecase.auth.recordlogin.RecordLoginUseCase;
import com.ligitabl.app.usecase.auth.register.RegisterCommand;
import com.ligitabl.app.usecase.auth.register.RegisterResult;
import com.ligitabl.app.usecase.auth.register.RegisterUseCase;
import com.ligitabl.app.usecase.prediction.ensureregistered.RegisterOnSignIn;
import com.ligitabl.model.domain.identity.Email;
import com.ligitabl.model.domain.identity.Password;
import com.ligitabl.model.domain.identity.Role;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.repo.SeasonPredictionRepo;
import com.ligitabl.model.repo.SeasonRepo;
import com.ligitabl.model.repo.UserRepo;
import com.ligitabl.model.shared.InvalidValueException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@ConditionalOnWebApplication
@Controller
@RequestMapping("/auth")
@RequiredArgsConstructor
@Slf4j
public class AuthController {
    private final SeasonPredictionRepo predictionRepo;
    private final RegisterUseCase registerUseCase;
    private final RegisterOnSignIn registerOnSignIn;
    private final UserRepo userRepo;
    private final RecordLoginUseCase recordLoginUseCase;
    private final VerifyCredentialsUseCase verifyCredentialsUseCase;
    private final SeasonRepo seasonRepo;
    private final CompetitionDefaults competitionDefaults;
    private final RememberMeServices rememberMeServices;
    private final RequestPasswordResetUseCase requestPasswordResetUseCase;
    private final ResetPasswordUseCase resetPasswordUseCase;
    private final VerifyEmailUseCase verifyEmailUseCase;
    private final TurnstileClient turnstileClient;

    private static final Pattern IN_APP_BROWSER_USER_AGENT = Pattern.compile(
            "FBAN|FBAV|FB_IAB|FBIOS|Instagram|Line/|MicroMessenger|TikTok|Snapchat|Pinterest|LinkedInApp|WhatsApp|GSA/|KAKAOTALK|NAVER",
            Pattern.CASE_INSENSITIVE);

    private boolean isInAppBrowser(HttpServletRequest request) {
        String userAgent = request.getHeader("User-Agent");
        return userAgent != null && IN_APP_BROWSER_USER_AGENT.matcher(userAgent).find();
    }

    /** Runs before every handler, so a re-rendered form keeps its Turnstile widget. */
    @ModelAttribute
    void registerPageAttributes(Model model, HttpServletRequest request) {
        model.addAttribute("turnstileEnabled", turnstileClient.isEnabled());
        model.addAttribute("turnstileSiteKey", turnstileClient.getSiteKey());
        model.addAttribute("inAppBrowser", isInAppBrowser(request));
    }

    @GetMapping("/register")
    public String showRegisterForm(Model model, HttpServletRequest request) {
        request.getSession(true);
        model.addAttribute("pageTitle", "Register");
        model.addAttribute("registerForm", new RegisterForm());
        return "auth/register";
    }

    @PostMapping("/register")
    public String register(
            @Valid @ModelAttribute RegisterForm form,
            BindingResult bindingResult,
            // Our own field (see register.html) — the widget's empty cf-turnstile-response won on
            // document order and broke verification. That name stays as a fallback.
            @RequestParam(name = "turnstileToken", required = false) String turnstileToken,
            @RequestParam(name = "cf-turnstile-response", required = false) String widgetTurnstileToken,
            RedirectAttributes redirectAttributes,
            Model model,
            HttpServletRequest request,
            HttpServletResponse response) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("pageTitle", "Register");
            return "auth/register";
        }

        if (!form.getPassword().equals(form.getConfirmPassword())) {
            bindingResult.rejectValue("confirmPassword", "password.mismatch", "Passwords do not match");
            model.addAttribute("pageTitle", "Register");
            return "auth/register";
        }

        if (turnstileClient.isEnabled()) {
            String submittedToken =
                    (turnstileToken != null && !turnstileToken.isBlank()) ? turnstileToken : widgetTurnstileToken;
            String turnstileFailure = verifyTurnstile(submittedToken, request);
            if (turnstileFailure != null) {
                response.setStatus(HttpStatus.BAD_REQUEST.value());
                model.addAttribute("error", turnstileFailure);
                model.addAttribute("email", form.getEmail());
                model.addAttribute("displayName", form.getDisplayName());
                return "auth/register";
            }
        }

        try {
            Email email = Email.create(form.getEmail());
            Password.Plaintext password = Password.Plaintext.create(form.getPassword());

            var registerCommand = new RegisterCommand(email, form.getDisplayName(), password);

            Either<UseCaseError, RegisterResult> registerResult = registerUseCase.execute(registerCommand);

            return registerResult.fold(
                    error -> {
                        model.addAttribute("error", error.getMessage());
                        model.addAttribute("email", form.getEmail());
                        model.addAttribute("displayName", form.getDisplayName());
                        return "auth/register";
                    },
                    result -> {
                        User user = userRepo.findByEmail(result.email())
                                .orElseThrow(() -> new IllegalStateException("Registered user not found"));
                        registerOnSignIn.execute(user.getId());

                        var authentication = authenticateUser(
                                user.getId(),
                                user.getPublicId().value(),
                                user.getEmail().value(),
                                user.getDisplayName(),
                                user.getRoles(),
                                request);

                        rememberMeServices.loginSuccess(request, response, authentication);

                        redirectAttributes.addFlashAttribute(
                                "message", "Welcome, " + result.displayName() + "! You're now logged in.");
                        redirectAttributes.addFlashAttribute("messageType", "success");

                        return savedOrDefault(request, response);
                    });
        } catch (InvalidValueException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("email", form.getEmail());
            model.addAttribute("displayName", form.getDisplayName());
            return "auth/register";
        }
    }

    /**
     * Returns null if Turnstile verification passed, or a user-facing error message if it didn't.
     * Never logs the token itself — only the failure reason.
     */
    private String verifyTurnstile(String turnstileToken, HttpServletRequest request) {
        if (turnstileToken == null || turnstileToken.isBlank()) {
            log.warn("[TURNSTILE_VERIFY_FAILED] reason=missing-token");
            return "Verification failed, please try again";
        }

        Either<TurnstileError, TurnstileVerifyResponse> result =
                turnstileClient.verify(turnstileToken, request.getRemoteAddr());

        if (result.isLeft()) {
            log.warn("[TURNSTILE_VERIFY_FAILED] reason={}", result.getLeft());
            return "Verification failed, please try again";
        }

        return null;
    }

    @GetMapping("/login")
    public String showLoginForm(Model model, HttpServletRequest request) {
        request.getSession(true);
        model.addAttribute("pageTitle", "Login");
        model.addAttribute("isDemo", true);

        // If Spring Security redirected here from a protected page, treat this like logout.
        // We clear prediction + prefs localStorage (same as manual logout) to avoid stale client state.
        HttpSession session = request.getSession(false);
        Object saved = session == null ? null : session.getAttribute("SPRING_SECURITY_SAVED_REQUEST");
        if (saved instanceof SavedRequest) {
            model.addAttribute("clearTablePrediction", true);
            model.addAttribute("clearPrefs", true);
        }
        return "auth/login";
    }

    @ModelAttribute("loginForm")
    public LoginForm loginForm() {
        return new LoginForm();
    }

    @PostMapping("/login")
    public String login(
            @Valid @ModelAttribute LoginForm form,
            BindingResult bindingResult,
            RedirectAttributes redirectAttributes,
            Model model,
            HttpServletRequest request,
            HttpServletResponse response) {

        if (bindingResult.hasErrors()) {
            model.addAttribute("pageTitle", "Login");
            model.addAttribute("loginForm", form);
            return "auth/login";
        }

        try {
            Email email = Email.create(form.getEmail());
            Password.Plaintext password = Password.Plaintext.create(form.getPassword());

            User user = verifyCredentialsUseCase.execute(email, password).fold(invalid -> null, found -> found);

            if (user == null) {
                model.addAttribute("error", "Invalid email or password");
                model.addAttribute("pageTitle", "Login");
                model.addAttribute("loginForm", form);
                return "auth/login";
            }

            recordLoginUseCase.execute(user.getId());
            registerOnSignIn.execute(user.getId());

            var authentication = authenticateUser(
                    user.getId(),
                    user.getPublicId().value(),
                    user.getEmail().value(),
                    user.getDisplayName(),
                    user.getRoles(),
                    request);

            rememberMeServices.loginSuccess(request, response, authentication);

            boolean switchedUserInExistingSession = isDifferentAuthenticatedSessionUser(request, user);
            // While the setup is unused, the guest draft is what they'll save as it.
            boolean setupUsed = predictionRepo
                    .findByUserAndSeason(user.getId(), getActiveSeason().getId())
                    .map(prediction -> !prediction.isSetupAvailable())
                    .orElse(false);

            if (switchedUserInExistingSession || setupUsed) {
                redirectAttributes.addFlashAttribute("clearTablePrediction", true);
                redirectAttributes.addFlashAttribute("clearPrefs", true);

                if (switchedUserInExistingSession) {
                    log.info(
                            "User {} logged in over an existing authenticated session, clearing localStorage",
                            user.getId());
                }
                if (setupUsed) {
                    log.info(
                            "User {} has already set up their table, will clear auth/guest localStorage", user.getId());
                }
            }

            return savedOrDefault(request, response);
        } catch (InvalidValueException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("pageTitle", "Login");
            model.addAttribute("loginForm", form);
            return "auth/login";
        }
    }

    @GetMapping("/logout")
    public String logout(RedirectAttributes redirectAttributes, HttpServletRequest request) {
        try {
            // While the authentication is still in the security context: the remember-me logout
            // handler needs it to revoke the DB token, not just cancel the cookie.
            request.logout();
        } catch (Exception e) {
            log.warn("Failed to perform servlet logout", e);
        }

        SecurityContextHolder.clearContext();

        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }

        // Signal frontend to clear localStorage on logout. Only here are players' own drafts cleared:
        // the login page also follows an expired session, which must not cost them unsaved changes.
        redirectAttributes.addFlashAttribute("clearTablePrediction", true);
        redirectAttributes.addFlashAttribute("clearDrafts", true);
        redirectAttributes.addFlashAttribute("clearPrefs", true);

        redirectAttributes.addFlashAttribute("message", "You've been logged out. See you next time!");
        redirectAttributes.addFlashAttribute("messageType", "info");

        return "redirect:/";
    }

    @GetMapping("/forgot-password")
    public String showForgotPasswordForm(Model model, HttpServletRequest request) {
        request.getSession(true);
        model.addAttribute("pageTitle", "Forgot Password");
        model.addAttribute("forgotPasswordForm", new ForgotPasswordForm());
        return "auth/forgot-password";
    }

    @PostMapping("/forgot-password")
    public String forgotPassword(
            @Valid @ModelAttribute ForgotPasswordForm form, BindingResult bindingResult, Model model) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("pageTitle", "Forgot Password");
            return "auth/forgot-password";
        }

        var result = requestPasswordResetUseCase.execute(form.getEmail());
        if (result.isLeft()) {
            log.error("Error processing forgot password request");
            model.addAttribute("error", "An error occurred. Please try again later.");
            model.addAttribute("pageTitle", "Forgot Password");
            return "auth/forgot-password";
        }

        model.addAttribute(
                "success", "If an account exists with this email, you will receive password reset instructions.");
        model.addAttribute("pageTitle", "Forgot Password");
        model.addAttribute("forgotPasswordForm", new ForgotPasswordForm());
        return "auth/forgot-password";
    }

    @GetMapping("/reset-password")
    public String showResetPasswordForm(
            @RequestParam(required = false) String token, Model model, HttpServletRequest request) {
        request.getSession(true);

        if (token == null || token.isBlank()) {
            model.addAttribute("error", "Invalid password reset link.");
            model.addAttribute("pageTitle", "Login");
            return "auth/login";
        }

        model.addAttribute("pageTitle", "Reset Password");
        ResetPasswordForm form = new ResetPasswordForm();
        form.setToken(token);
        model.addAttribute("resetPasswordForm", form);
        return "auth/reset-password";
    }

    @GetMapping("/verify-email")
    public String verifyEmail(@RequestParam(required = false) String token, Model model, HttpServletRequest request) {
        request.getSession(true);
        model.addAttribute("pageTitle", "Verify Email");

        var result = verifyEmailUseCase.execute(token);

        String state = result.fold(
                error -> switch (error) {
                    case VerifyEmailError.TokenAlreadyUsed __ -> "already-used";
                    case VerifyEmailError.TokenExpired __ -> "expired";
                    case VerifyEmailError.InvalidToken __ -> "invalid";
                },
                success -> switch (success) {
                    case VerifyEmailResult.Success verified -> {
                        model.addAttribute("verifiedEmail", verified.email());
                        yield "success";
                    }
                });

        model.addAttribute("state", state);
        return "auth/verify-email";
    }

    @PostMapping("/reset-password")
    public String resetPassword(
            @Valid @ModelAttribute ResetPasswordForm form,
            BindingResult bindingResult,
            RedirectAttributes redirectAttributes,
            Model model) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("pageTitle", "Reset Password");
            return "auth/reset-password";
        }

        if (!form.getNewPassword().equals(form.getConfirmPassword())) {
            bindingResult.rejectValue("confirmPassword", "password.mismatch", "Passwords do not match");
            model.addAttribute("pageTitle", "Reset Password");
            return "auth/reset-password";
        }

        var result = resetPasswordUseCase.execute(form.getToken(), form.getNewPassword());

        return result.fold(
                error -> {
                    String errorMessage =
                            switch (error) {
                                case ResetPasswordError.InvalidToken
                                __ -> "Invalid or expired reset link. Please request a new one.";
                                case ResetPasswordError.TokenExpired
                                __ -> "This reset link has expired. Please request a new one.";
                                case ResetPasswordError.TokenAlreadyUsed
                                __ -> "This reset link has already been used. Please request a new one.";
                                case ResetPasswordError.WeakPassword weak -> weak.reason();
                            };

                    model.addAttribute("error", errorMessage);
                    model.addAttribute("pageTitle", "Reset Password");
                    return "auth/reset-password";
                },
                success -> {
                    redirectAttributes.addFlashAttribute(
                            "message", "Password reset successful! You can now log in with your new password.");
                    redirectAttributes.addFlashAttribute("messageType", "success");
                    return "redirect:/auth/login";
                });
    }

    @Data
    public static class RegisterForm {
        @NotBlank(message = "Email is required")
        @jakarta.validation.constraints.Email(message = "Invalid email format")
        private String email;

        @NotBlank(message = "Display name is required")
        @Size(min = 3, max = 30, message = "Display name must be between 3 and 30 characters")
        @jakarta.validation.constraints.Pattern(
                regexp = "^[a-zA-Z0-9 ]+$",
                message = "Display name may only contain letters, numbers and spaces")
        private String displayName;

        @NotBlank(message = "Password is required")
        @Size(min = 8, message = "Password must be at least 8 characters")
        private String password;

        @NotBlank(message = "Confirm password is required")
        private String confirmPassword;

        private boolean rememberMe = true;
    }

    @Data
    public static class LoginForm {
        @NotBlank(message = "Email is required")
        @jakarta.validation.constraints.Email(message = "Invalid email format")
        private String email;

        @NotBlank(message = "Password is required")
        private String password;

        private boolean rememberMe = true;
    }

    @Data
    public static class ForgotPasswordForm {
        @NotBlank(message = "Email is required")
        @jakarta.validation.constraints.Email(message = "Invalid email format")
        private String email;
    }

    @Data
    public static class ResetPasswordForm {
        @NotBlank(message = "Token is required")
        private String token;

        @NotBlank(message = "Password is required")
        @Size(min = 8, message = "Password must be at least 8 characters")
        private String newPassword;

        @NotBlank(message = "Confirm password is required")
        private String confirmPassword;
    }

    /**
     * Helper method to authenticate a user and create a session
     */
    private Authentication authenticateUser(
            UUID userId,
            String publicId,
            String email,
            String displayName,
            Set<Role> roles,
            HttpServletRequest request) {
        // Create authentication token with user details and roles
        List<SimpleGrantedAuthority> authorities = roles.stream()
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role.name()))
                .collect(Collectors.toList());

        Authentication authentication = new UsernamePasswordAuthenticationToken(
                new WebUserDetails(userId, publicId, email, displayName, "", authorities), null, authorities);

        SecurityContextHolder.getContext().setAuthentication(authentication);

        // Create session and store security context
        HttpSession session = request.getSession(true);
        session.setAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, SecurityContextHolder.getContext());

        return authentication;
    }

    private boolean isDifferentAuthenticatedSessionUser(HttpServletRequest request, User loginUser) {
        HttpSession session = request.getSession(false);
        if (session == null || loginUser == null) {
            return false;
        }

        Object contextObj = session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        if (!(contextObj instanceof SecurityContext securityContext)) {
            return false;
        }

        Authentication existingAuth = securityContext.getAuthentication();
        if (existingAuth == null || !existingAuth.isAuthenticated()) {
            return false;
        }

        Object principal = existingAuth.getPrincipal();
        if (principal instanceof WebUserDetails webUserDetails) {
            return !loginUser.getId().equals(webUserDetails.getUserId());
        }

        String loginEmail = loginUser.getEmail().value();
        if (principal instanceof UserDetails userDetails) {
            return !loginEmail.equalsIgnoreCase(userDetails.getUsername());
        }

        if (principal instanceof String name) {
            if ("anonymousUser".equalsIgnoreCase(name)) {
                return false;
            }
            return !loginEmail.equalsIgnoreCase(name);
        }

        return false;
    }

    private String savedOrDefault(HttpServletRequest request, HttpServletResponse response) {
        RequestCache requestCache = new HttpSessionRequestCache();
        SavedRequest saved = requestCache.getRequest(request, response);
        if (saved != null) {
            requestCache.removeRequest(request, response);
            return "redirect:" + saved.getRedirectUrl();
        }
        return "redirect:/my-table";
    }

    private Season getActiveSeason() {
        return seasonRepo
                .findActiveSeason(competitionDefaults.defaultCompetitionSlug())
                .orElseThrow(() -> new IllegalStateException("No active season available"));
    }
}
