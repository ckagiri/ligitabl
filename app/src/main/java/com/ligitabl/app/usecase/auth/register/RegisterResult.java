package com.ligitabl.app.usecase.auth.register;

import java.util.Set;
import java.util.UUID;

import com.ligitabl.model.domain.identity.Email;
import com.ligitabl.model.domain.identity.PublicId;
import com.ligitabl.model.domain.identity.Role;

public record RegisterResult(UUID userId, PublicId publicId, Email email, String displayName, Set<Role> roles) {}
