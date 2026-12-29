package com.ligitabl.app.auth.security;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.RememberMeAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.event.InteractiveAuthenticationSuccessEvent;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import com.ligitabl.app.usecase.auth.recordlogin.RecordLoginUseCase;
import com.ligitabl.app.usecase.prediction.ensureregistered.RegisterOnSignIn;

class RememberMeLoginListenerTest {

    private final RecordLoginUseCase recordLogin = mock(RecordLoginUseCase.class);
    private final RegisterOnSignIn registerOnSignIn = mock(RegisterOnSignIn.class);
    private final RememberMeLoginListener listener = new RememberMeLoginListener(recordLogin, registerOnSignIn);

    private final List<SimpleGrantedAuthority> roles = List.of(new SimpleGrantedAuthority("ROLE_PLAYER"));
    private final WebUserDetails user =
            new WebUserDetails(UUID.randomUUID(), "ABCDE23456", "alice@example.com", "Alice", "", roles);

    @Test
    void aRememberedUserIsRecordedAndRegistered() {
        signIn(new RememberMeAuthenticationToken("key", user, roles));

        verify(recordLogin).execute(user.getUserId());
        verify(registerOnSignIn).execute(user.getUserId());
    }

    @Test
    void otherSignInsAreLeftToTheirOwnHandlers() {
        signIn(new UsernamePasswordAuthenticationToken(user, null, roles));

        verifyNoInteractions(recordLogin, registerOnSignIn);
    }

    private void signIn(Authentication authentication) {
        listener.onAuthenticationSuccess(new InteractiveAuthenticationSuccessEvent(authentication, getClass()));
    }
}
