package com.ligitabl.model.repo;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.ligitabl.model.domain.prediction.SeasonPrediction;

public interface SeasonPredictionRepo {
    Optional<SeasonPrediction> findByUserAndSeason(UUID userId, UUID seasonId);

    boolean existsByUserAndSeason(UUID userId, UUID seasonId);

    SeasonPrediction save(SeasonPrediction prediction);

    /**
     * Predictions that play in {@code roundPosition}, or that already have a submission for it.
     * A swap moves atRoundNumber forward, so for a past round only the submission still shows who played.
     */
    List<SeasonPrediction> findRoundParticipants(UUID seasonId, int roundPosition);

    /** All-time count of season predictions per user, across every season. */
    Map<UUID, Integer> countByUserIds(Collection<UUID> userIds);

    /** Total swap count per user, scoped to a single season. */
    Map<UUID, Integer> sumSwapCountsByUserIdsAndSeason(Collection<UUID> userIds, UUID seasonId);

    /** All-time total swap count per user, across every season. */
    Map<UUID, Integer> sumSwapCountsByUserIds(Collection<UUID> userIds);

    /**
     * Users who changed their table this season, including changes that record no swap. Misses
     * older rows whose pre-season swaps are only in the history: check the swap count too.
     */
    Set<UUID> findActedUserIds(Collection<UUID> userIds, UUID seasonId);

    void deleteByUserId(UUID userId);
}
