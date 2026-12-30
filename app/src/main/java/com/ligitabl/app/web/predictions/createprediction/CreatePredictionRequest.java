package com.ligitabl.app.web.predictions.createprediction;

import java.util.List;
import java.util.Objects;

/**
 * The one-time setup: any number of swaps, or none, applied to the user's current table.
 *
 * <p>Example JSON: {@code { "swaps": [{"teamACode": "MCI", "teamBCode": "ARS"}] }}</p>
 */
public record CreatePredictionRequest(List<SwapPair> swaps) {
    public CreatePredictionRequest {
        Objects.requireNonNull(swaps, "swaps is required");
    }

    public record SwapPair(String teamACode, String teamBCode) {}
}
