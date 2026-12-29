package com.ligitabl.app.usecase.prediction.ensureregistered;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import com.ligitabl.app.shared.Either;

class RegisterOnSignInTest {

    private final EnsureRegisteredUseCase ensureRegistered = mock(EnsureRegisteredUseCase.class);
    private final RegisterOnSignIn registerOnSignIn = new RegisterOnSignIn(ensureRegistered);
    private final UUID userId = UUID.randomUUID();

    @Test
    void registersTheUser() {
        when(ensureRegistered.execute(userId)).thenReturn(Either.right(new Registration(null, null)));

        registerOnSignIn.execute(userId);

        verify(ensureRegistered).execute(userId);
    }

    @Test
    void aRefusedRegistrationDoesNotReachTheCaller() {
        when(ensureRegistered.execute(userId)).thenReturn(Either.left(new RegistrationError.SeasonNotOpen()));

        assertThatCode(() -> registerOnSignIn.execute(userId)).doesNotThrowAnyException();
    }

    @Test
    void aFailedRegistrationDoesNotReachTheCaller() {
        when(ensureRegistered.execute(userId)).thenThrow(new DuplicateKeyException("two sign-ins at once"));

        assertThatCode(() -> registerOnSignIn.execute(userId)).doesNotThrowAnyException();
    }
}
