package com.ligitabl.app.usecase.leaderboard.getleaderboard;

import java.util.List;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;

import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.shared.Either;
import com.ligitabl.model.domain.league.PhaseRules;
import com.ligitabl.model.domain.league.PhaseType;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.RoundSpan;
import com.ligitabl.model.repo.CompetitionRepo;
import com.ligitabl.model.repo.ContestRepo;
import com.ligitabl.model.repo.LeaderboardRepo;
import com.ligitabl.model.repo.RoundRepo;
import com.ligitabl.model.repo.SeasonRepo;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Leaderboard for the default competition's main contest, filtered by phase (S1-S8, Q1-Q4, H1-H2, FS).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GetLeaderboardUseCase {
    private final LeaderboardRepo leaderboardRepo;
    private final CompetitionRepo competitionRepo;
    private final SeasonRepo seasonRepo;
    private final ContestRepo contestRepo;
    private final RoundRepo roundRepo;
    private final CompetitionDefaults competitionDefaults;

    public Either<GetLeaderboardError, GetLeaderboardResult> execute(GetLeaderboardQuery query) {
        var competition = competitionRepo
                .findBySlug(competitionDefaults.defaultCompetitionSlug())
                .orElse(null);
        if (competition == null) {
            return Either.left(new GetLeaderboardError.DefaultCompetitionNotFound());
        }

        if (competition.getPhases() == null || competition.getPhases().isEmpty()) {
            return Either.left(new GetLeaderboardError.PhasesNotConfigured());
        }

        var season = seasonRepo.findActiveSeason(competition.getId()).orElse(null);
        if (season == null) {
            return Either.left(new GetLeaderboardError.ActiveSeasonNotFound());
        }

        var contest = contestRepo.findMainBySeasonId(season.getId()).orElse(null);
        if (contest == null) {
            return Either.left(new GetLeaderboardError.MainContestNotFound());
        }

        Round currentRound = season.getCurrentRoundId() != null
                ? roundRepo.findById(season.getCurrentRoundId()).orElse(null)
                : null;
        Integer effectivePosition = currentRound != null ? PhaseRules.effectivePosition(currentRound) : null;

        List<RoundSpan> phases = withVisibleHalves(competition.getPhases(), currentRound);

        RoundSpan phase =
                query.phase() == null ? preferredPhase(phases, query.preferredType(), effectivePosition) : null;
        if (phase == null) {
            phase = PhaseRules.resolvePhase(phases, query.phase(), effectivePosition);
        }
        if (phase == null) {
            return Either.left(new GetLeaderboardError.InvalidPhase(query.phase()));
        }

        int offset = query.offset() != null ? query.offset() : 0;
        int limit = query.limit() != null ? query.limit() : 100;

        var response = leaderboardRepo.computeLeaderboard(
                contest.getId(), season.getId(), phase.getFrom(), phase.getTo(), query.userId(), offset, limit, true);

        return Either.right(GetLeaderboardResult.builder()
                .contestId(contest.getId())
                .phase(phase)
                .currentSprint(currentPhase(phases, PhaseType.SPRINT, effectivePosition))
                .currentQuarter(currentPhase(phases, PhaseType.QUARTER, effectivePosition))
                .currentHalf(currentPhase(phases, PhaseType.HALF, effectivePosition))
                .effectiveToRound(response.effectiveToRound())
                .rankings(response.entries())
                .phases(phases)
                .userEntry(response.userEntry())
                .userInCurrentPage(response.userInCurrentPage())
                .userPageOffset(response.userPageOffset())
                .totalParticipants(response.totalParticipants())
                .hasNext(response.hasNext())
                .hasPrevious(response.hasPrevious())
                .offset(offset)
                .limit(limit)
                .build());
    }

    // The current phase of the preferred type, or null to fall back to the default (no preference,
    // no current round, or halves aren't shown yet).
    private static RoundSpan preferredPhase(List<RoundSpan> phases, PhaseType type, Integer effectivePosition) {
        if (type == PhaseType.FULL_SEASON) {
            return phases.stream()
                    .filter(p -> p.getType() == PhaseType.FULL_SEASON)
                    .findFirst()
                    .orElse(null);
        }
        return type != null ? currentPhase(phases, type, effectivePosition) : null;
    }

    private static RoundSpan currentPhase(List<RoundSpan> phases, PhaseType type, Integer effectivePosition) {
        if (effectivePosition == null) return null;
        return PhaseRules.phaseOfTypeContaining(phases, type, effectivePosition).orElse(null);
    }

    // Halves join once the second half begins; before that, H1 would repeat the full season. This
    // reads the round's own position: the effective one lags until that round is finalized.
    private static List<RoundSpan> withVisibleHalves(List<RoundSpan> phases, Round currentRound) {
        List<RoundSpan> halves = PhaseRules.halvesOf(phases);
        if (halves.isEmpty()
                || currentRound == null
                || currentRound.getPosition() < halves.get(1).getFrom()) {
            return phases;
        }
        return Stream.concat(phases.stream(), halves.stream()).toList();
    }
}
