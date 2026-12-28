package com.ligitabl.app.usecase.prediction.createprediction;

import java.util.UUID;

public record CreatePredictionResult(UUID predictionId, UUID entryId, int atRoundNumber, String message) {}
