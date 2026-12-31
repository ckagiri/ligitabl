package com.ligitabl.model.repo;

import java.util.UUID;

import com.ligitabl.model.query.LeaderboardResponse;

/**
 * Contest leaderboards, aggregated from round results.
 *
 * Tiebreaker order:
 * 1. total_score DESC
 * 2. total_zeroes DESC
 * 3. max_score DESC
 * 4. total_swaps DESC (the one-time setup isn't one of them)
 * 5. last_swap_at DESC NULLS LAST (the later swap or setup wins; having made neither loses)
 * 6. predicted_at DESC NULLS LAST (between two who never swapped, the later to join)
 * 7. public_id ASC (unique, so no ties remain)
 */
public interface LeaderboardRepo {
    /**
     * @param fromRound start of round range (inclusive)
     * @param toRound end of round range (inclusive)
     * @param userId optional user to resolve ranking details for
     * @param activeOnly when true, exclude soft-removed members; when false, include them as former members
     */
    LeaderboardResponse computeLeaderboard(
            UUID contestId,
            UUID seasonId,
            int fromRound,
            int toRound,
            UUID userId,
            int offset,
            int limit,
            boolean activeOnly);

    /** The highest round position with finalized standings within the inclusive range, or null if none. */
    Integer resolveEffectiveToRound(UUID seasonId, int fromRound, int toRound);
}
