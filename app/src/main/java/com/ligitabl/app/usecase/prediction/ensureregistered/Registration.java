package com.ligitabl.app.usecase.prediction.ensureregistered;

import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.prediction.SeasonPrediction;

/** The user's table in {@code season}, whether it was just created or already there. */
public record Registration(Season season, SeasonPrediction prediction) {}
