package com.ligitabl.app.rest.leaderboard;

import java.time.Instant;

import lombok.Builder;

@Builder
public record LeaderboardEntryDto(
        int position,
        String publicId,
        String displayName,
        int totalScore,
        int roundScore,
        int maxScore,
        int totalZeroes,
        int totalSwaps,
        Instant lastSwapAt,
        Integer joinedAtGw,
        int movement) {}
