package com.ligitabl.app.usecase.prediction.getmyseason;

import java.util.UUID;

/**
 * @param from first gameweek to show; null for the start of the season
 * @param to last gameweek to show; null for the latest
 */
public record GetMySeasonQuery(UUID userId, Integer from, Integer to) {}
