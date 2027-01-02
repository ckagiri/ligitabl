package com.ligitabl.model.repo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ligitabl.model.domain.prediction.RoundResult;
import com.ligitabl.model.query.GameweekResult;

public interface RoundResultRepo {
    RoundResult save(RoundResult result);

    Optional<RoundResult> findByRoundSubmissionId(UUID submissionId);

    List<RoundResult> findBySeasonAndRoundPositionRange(UUID seasonId, int fromRound, int toRound);

    List<RoundResult> findByUserAndSeasonAndRoundPositionRange(UUID userId, UUID seasonId, int fromRound, int toRound);

    Optional<RoundResult> findByUserAndSeasonAndRound(UUID userId, UUID seasonId, int roundPosition);

    /** The user's scored rounds in the season up to {@code toRound}, in round order. */
    List<GameweekResult> findGameweekResults(UUID userId, UUID seasonId, int toRound);

    Optional<RoundResult> findLatestByUserAndSeason(UUID userId, UUID seasonId);

    /** Deletes every round result reachable via this user's round submissions (no direct fk_user_id on t_round_result). */
    void deleteByUserId(UUID userId);
}
