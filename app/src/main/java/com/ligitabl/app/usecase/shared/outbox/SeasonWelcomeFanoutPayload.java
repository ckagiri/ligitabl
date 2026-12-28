package com.ligitabl.app.usecase.shared.outbox;

import java.util.UUID;

public record SeasonWelcomeFanoutPayload(UUID seasonId) {}
