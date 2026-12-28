package com.ligitabl.app.usecase.shared.auth;

import java.util.Set;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.errors.AuthenticationError;
import com.ligitabl.model.domain.identity.PublicId;
import com.ligitabl.model.domain.identity.Role;

public interface TokenGenerator {
    String generateAccessToken(PublicId publicId, Set<Role> roles);

    Either<AuthenticationError, TokenClaims> validateToken(String token);

    record TokenClaims(PublicId publicId, Set<Role> roles) {}
}
