package com.ligitabl.api.ui.testdata;

import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.ligitabl.api.testsupport.TestIds;
import com.ligitabl.model.domain.identity.Email;
import com.ligitabl.model.domain.identity.Password;
import com.ligitabl.model.domain.identity.PublicId;
import com.ligitabl.model.domain.identity.Role;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.repo.UserRepo;

import lombok.RequiredArgsConstructor;
import lombok.Setter;

/** A player with a verified email who can log in with {@link #PASSWORD}. */
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@RequiredArgsConstructor
@Setter
public class UserBuilder {

    public static final String PASSWORD = "ui-test-password";

    /** Hashed once per run: BCrypt is slow by design. */
    private static volatile String passwordHash;

    private final UserRepo userRepo;
    private final PasswordEncoder passwordEncoder;

    private String email = "player" + Seq.next() + "@example.com";
    private String displayName = "Test Player";

    public User build() {
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        return userRepo.create(User.builder()
                .id(UUID.randomUUID())
                .publicId(PublicId.create(TestIds.randomPublicId()))
                .email(Email.create(email))
                .displayName(displayName)
                .password(Password.Hashed.of(passwordHash))
                .roles(Set.of(Role.PLAYER))
                .emailVerified(true)
                .build());
    }
}
