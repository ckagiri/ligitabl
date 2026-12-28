package com.ligitabl.app.usecase.contest.renewcontest;

import java.util.UUID;

public record RenewContestResult(UUID renewedContestId, String joinCode) {}
