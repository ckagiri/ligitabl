package com.ligitabl.app.usecase.prediction.getmyseason;

import com.ligitabl.model.domain.prediction.HitDistribution;

/**
 * One scored gameweek of a player's season.
 *
 * @param picks how many picks fell in each band
 * @param pointsLost points lost to the picks in each band
 */
public record Gameweek(int round, int score, HitDistribution picks, HitDistribution pointsLost) {}
