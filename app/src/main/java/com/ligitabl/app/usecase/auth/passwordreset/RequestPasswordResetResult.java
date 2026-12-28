package com.ligitabl.app.usecase.auth.passwordreset;

public sealed interface RequestPasswordResetResult {
    record EmailSent(String email) implements RequestPasswordResetResult {}
}
