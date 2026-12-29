package com.ligitabl.app.usecase.prediction.ensureregistered;

import java.util.UUID;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Registers a user as they sign up or sign in. It never throws: a failed registration must not
 * cost them the sign-in, and saving a setup registers them anyway.
 *
 * <p>Call it outside any transaction. A database error inside one would abort the caller's work,
 * and a signup's user row has to be committed first.
 *
 * <p>Impersonation doesn't call it: an admin looking at an account must not enter it.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RegisterOnSignIn {

    private final EnsureRegisteredUseCase ensureRegistered;

    public void execute(UUID userId) {
        try {
            ensureRegistered.execute(userId).peekLeft(error -> logSkipped(userId, error));
        } catch (RuntimeException e) {
            log.error("[SIGN_IN_REGISTRATION_FAILED] userId={}", userId, e);
        }
    }

    private void logSkipped(UUID userId, RegistrationError error) {
        switch (error) {
            case RegistrationError.CurrentRoundNotFound e -> log.warn(
                    "[SIGN_IN_REGISTRATION_SKIPPED] userId={} error={}", userId, e);
            case RegistrationError.MainContestNotFound e -> log.warn(
                    "[SIGN_IN_REGISTRATION_SKIPPED] userId={} error={}", userId, e);
            default -> log.debug("[SIGN_IN_REGISTRATION_SKIPPED] userId={} error={}", userId, error);
        }
    }
}
