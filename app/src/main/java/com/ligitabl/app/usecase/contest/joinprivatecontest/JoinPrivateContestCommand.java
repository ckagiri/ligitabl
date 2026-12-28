package com.ligitabl.app.usecase.contest.joinprivatecontest;

import java.util.UUID;

public record JoinPrivateContestCommand(UUID userId, String joinCode) {}
