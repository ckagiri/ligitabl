package com.ligitabl.app.shared.errors;

public record AuthorizationError(String message) implements UseCaseError {
    @Override
    public String getMessage() {
        return message;
    }
}
