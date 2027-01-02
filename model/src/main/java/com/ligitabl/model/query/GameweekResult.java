package com.ligitabl.model.query;

import com.ligitabl.model.domain.prediction.RoundResult;

/** A player's result with the round it belongs to, which {@link RoundResult} doesn't carry. */
public record GameweekResult(int round, RoundResult result) {}
