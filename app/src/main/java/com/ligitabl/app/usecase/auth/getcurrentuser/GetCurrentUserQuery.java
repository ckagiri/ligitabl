package com.ligitabl.app.usecase.auth.getcurrentuser;

import com.ligitabl.model.domain.identity.PublicId;

public record GetCurrentUserQuery(PublicId publicId) {}
