package com.ligitabl.app.usecase.contest.regeneratecontestcode;

import java.util.UUID;

public record RegenerateContestCodeResult(UUID contestId, String joinCode) {}
