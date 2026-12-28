package com.ligitabl.app.usecase.contest.renewcontest;

import java.util.UUID;

public record RenewContestCommand(UUID userId, UUID contestId, String toSprintCode) {}
