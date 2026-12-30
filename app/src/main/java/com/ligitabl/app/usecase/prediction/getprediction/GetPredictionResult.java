package com.ligitabl.app.usecase.prediction.getprediction;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.ligitabl.app.usecase.prediction.shared.EditMode;
import com.ligitabl.app.usecase.prediction.shared.RankingSource;
import com.ligitabl.model.domain.prediction.RoundSwap;

public record GetPredictionResult(
        UUID predictionId,
        UUID seasonId,
        Integer atRoundNumber,
        int currentRoundNumber,
        String roundStatus,
        boolean seasonCompleted,
        RankingSource rankingSource,
        List<PredictionRankDto> rankings,
        List<RoundSwap> swaps,
        Instant lastSwapAt,
        EditMode editMode,
        SwapStatus swapStatus) {

    public record SwapStatus(boolean canSwap, String blockedReason, Instant nextSwapAt, Double hoursUntilNext) {

        public static SwapStatus allowed() {
            return new SwapStatus(true, null, null, null);
        }

        public static SwapStatus blocked(String reason) {
            return new SwapStatus(false, reason, null, null);
        }

        public static SwapStatus cooldown(Instant nextSwapAt, double hoursUntilNext) {
            return new SwapStatus(false, "COOLDOWN_ACTIVE", nextSwapAt, hoursUntilNext);
        }
    }
}
