package com.ligitabl.app.usecase.shared.outbox;

import java.util.UUID;

public record RoundLockedPayload(UUID seasonId, UUID roundId, int roundPosition) {}
