package com.ligitabl.app.usecase.contest.togglecontestjoining;

import java.util.UUID;

public record ToggleContestJoiningResult(UUID contestId, boolean isOpen) {}
