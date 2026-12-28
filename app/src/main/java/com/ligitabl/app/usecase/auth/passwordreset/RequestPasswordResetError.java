package com.ligitabl.app.usecase.auth.passwordreset;

public sealed interface RequestPasswordResetError {
    record UnexpectedError() implements RequestPasswordResetError {}
}
