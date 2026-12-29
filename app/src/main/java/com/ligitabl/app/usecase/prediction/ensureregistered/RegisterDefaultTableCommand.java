package com.ligitabl.app.usecase.prediction.ensureregistered;

import com.ligitabl.model.domain.contest.Contest;
import com.ligitabl.model.domain.league.Season;

/**
 * Writes the round-0 registration a user would have got by signing in during pre-season. Works
 * after predictions open, when a plain registration would resolve to a mid-season join.
 */
public record RegisterDefaultTableCommand(Season season, Contest mainContest) {}
