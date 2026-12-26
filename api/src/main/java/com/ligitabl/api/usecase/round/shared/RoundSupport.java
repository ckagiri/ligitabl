package com.ligitabl.api.usecase.round.shared;

import java.time.Clock;
import java.util.List;

import org.springframework.stereotype.Component;

import com.ligitabl.api.config.CompetitionDefaults;
import com.ligitabl.api.usecase.shared.HierarchyValidator;
import com.ligitabl.model.domain.league.Match;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.RoundStatus;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.repo.MatchRepo;
import com.ligitabl.model.repo.RoundRepo;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class RoundSupport {

    private final RoundRepo roundRepo;
    private final MatchRepo matchRepo;
    private final HierarchyValidator hierarchyValidator;
    private final CompetitionDefaults competitionDefaults;
    private final Clock clock;

    /**
     * What users may do with the round now, from its lifecycle flags, matches and the clock: it
     * locks at the first kickoff even if the feed lags. UNKNOWN for null. A round with no matches
     * loaded yet reads as OPEN, not {@link Round#computeStatus}'s COMPLETED.
     */
    public RoundStatus resolveStatus(Round round) {
        return round == null ? RoundStatus.UNKNOWN : resolveStatus(round, matchRepo.findByRoundId(round.getId()));
    }

    /** Like {@link #resolveStatus(Round)}, for callers that already hold the round's matches. */
    public RoundStatus resolveStatus(Round round, List<Match> matches) {
        if (round == null) {
            return RoundStatus.UNKNOWN;
        }
        return (matches == null || matches.isEmpty())
                ? RoundStatus.OPEN
                : round.computeStatusAt(matches, clock.instant());
    }

    /**
     * Like {@link #resolveStatus(Round)}, but the round's lifecycle flag beats the no-matches default.
     * {@code resolveStatus} returns OPEN for a round with no matches before checking FINALIZED, so a
     * scored round could accept a join. Use this for "may someone still join at this round?".
     */
    public RoundStatus resolveJoinEligibilityStatus(Round round) {
        if (round == null) {
            return RoundStatus.UNKNOWN;
        }
        return round.isFinalized() ? RoundStatus.FINALIZED : resolveStatus(round);
    }

    /** The default competition's current round status. */
    public RoundStatus currentRoundStatus() {
        return resolveStatus(resolveCurrentRound());
    }

    /** The default competition's current round. */
    public Round resolveCurrentRound() {
        return hierarchyValidator
                .resolveHierarchy(competitionDefaults.defaultCompetitionSlug())
                .fold(error -> null, HierarchyValidator.HierarchyContext::round);
    }

    /** The default competition's current round position, or 1 if unresolvable. */
    public int resolveCurrentRoundPosition() {
        Round round = resolveCurrentRound();
        return round != null ? round.getPosition() : 1;
    }

    /**
     * Resolves the current round for a specific season, for callers that already hold a Season
     * rather than assuming the default competition.
     */
    public Round resolveCurrentRound(Season season) {
        return season.getCurrentRoundId() == null
                ? null
                : roundRepo.findById(season.getCurrentRoundId()).orElse(null);
    }
}
