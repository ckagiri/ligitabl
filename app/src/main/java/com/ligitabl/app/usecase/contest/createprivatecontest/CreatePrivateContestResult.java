package com.ligitabl.app.usecase.contest.createprivatecontest;

import java.util.UUID;

public record CreatePrivateContestResult(UUID contestId, String joinCode) {}
