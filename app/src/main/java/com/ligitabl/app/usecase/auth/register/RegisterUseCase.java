package com.ligitabl.app.usecase.auth.register;

import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.UseCase;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.shared.errors.UseCaseErrors;
import com.ligitabl.app.shared.validation.RequestValidator;
import com.ligitabl.app.usecase.auth.emailverification.RequestEmailVerificationUseCase;
import com.ligitabl.app.usecase.auth.recordlogin.RecordLoginUseCase;
import com.ligitabl.app.usecase.shared.AdminAlerts;
import com.ligitabl.model.domain.identity.Email;
import com.ligitabl.model.domain.identity.Password;
import com.ligitabl.model.domain.identity.PasswordHasher;
import com.ligitabl.model.domain.identity.PublicIdGenerator;
import com.ligitabl.model.domain.identity.Role;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.repo.UserRepo;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class RegisterUseCase implements UseCase<RegisterCommand, Either<UseCaseError, RegisterResult>> {
    private final UserRepo userRepo;
    private final RecordLoginUseCase recordLoginUseCase;
    private final PasswordHasher passwordHasher;
    private final PublicIdGenerator publicIdGenerator;
    private final RequestValidator requestValidator;
    private final RequestEmailVerificationUseCase requestEmailVerificationUseCase;
    private final AdminAlerts adminAlerts;

    @Override
    public Either<UseCaseError, RegisterResult> execute(RegisterCommand command) {
        RegisterCommand normalized = normalize(command);

        return requestValidator.validate(normalized).flatMap(cmd -> {
            if (userRepo.existsByEmail(cmd.email())) {
                return Either.left(alreadyExists(cmd.email()));
            }

            UUID userId = UUID.randomUUID();
            Password.Hashed hashedPassword = passwordHasher.hash(cmd.password());

            User user = User.builder()
                    .id(userId)
                    .publicId(publicIdGenerator.generate(userId))
                    .email(cmd.email())
                    .displayName(cmd.displayName())
                    .password(hashedPassword)
                    .roles(Set.of(Role.PLAYER))
                    .emailVerified(false)
                    .build();

            User saved;
            try {
                saved = userRepo.create(user);
            } catch (DuplicateKeyException e) {
                // The check above can't stop two signups racing for one email; the constraint does.
                return Either.left(alreadyExists(cmd.email()));
            }
            // Registration counts as the first login
            recordLoginUseCase.execute(saved.getId());
            sendVerificationEmail(saved.getId());
            log.info("User registered successfully: {}", saved.getPublicId());
            adminAlerts.notifyNewUserSignup(
                    saved.getPublicId().value(),
                    saved.getDisplayName(),
                    saved.getEmail().value(),
                    "email registration");
            return Either.right(new RegisterResult(
                    saved.getId(), saved.getPublicId(), saved.getEmail(), saved.getDisplayName(), saved.getRoles()));
        });
    }

    private static UseCaseError alreadyExists(Email email) {
        return UseCaseErrors.conflict("User with email '" + email.value() + "' already exists");
    }

    /**
     * Verification email must never fail registration — the user can always
     * resend from the profile page.
     */
    private void sendVerificationEmail(UUID userId) {
        try {
            requestEmailVerificationUseCase
                    .execute(userId)
                    .peekLeft(error -> log.warn(
                            "[EMAIL_VERIFICATION] Post-registration send failed userId={} error={}", userId, error));
        } catch (Exception e) {
            log.warn("[EMAIL_VERIFICATION] Post-registration send failed userId={}", userId, e);
        }
    }

    private static RegisterCommand normalize(RegisterCommand command) {
        String name = command.displayName();
        String trimmed = name == null ? null : name.trim();
        return new RegisterCommand(command.email(), trimmed, command.password());
    }
}
