package com.ligitabl.app.usecase.shared.outbox;

import java.util.UUID;

public record SeasonWelcomePayload(UUID userId, String userEmail) {}
