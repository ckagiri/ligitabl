package com.ligitabl.app.usecase.leaderboard.getleaderboard;

import java.util.List;
import java.util.UUID;

import com.ligitabl.model.domain.league.RoundSpan;
import com.ligitabl.model.query.LeaderboardEntry;

import lombok.Builder;

@Builder
public record GetLeaderboardResult(
        UUID contestId,
        RoundSpan phase,
        RoundSpan currentSprint,
        RoundSpan currentQuarter,
        /** Null until halves are shown. */
        RoundSpan currentHalf,
        Integer effectiveToRound,
        List<LeaderboardEntry> rankings,
        List<RoundSpan> phases,
        LeaderboardEntry userEntry,
        boolean userInCurrentPage,
        int userPageOffset,
        int totalParticipants,
        boolean hasNext,
        boolean hasPrevious,
        int offset,
        int limit) {}
