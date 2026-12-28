package com.ligitabl.app.usecase.contest.getusercontestsummary;

import java.util.UUID;

public record GetUserContestSummaryQuery(UUID userId, String competitionSlug) {}
