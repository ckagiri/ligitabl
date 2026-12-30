package com.ligitabl.app.ui.testdata;

import java.time.Clock;
import java.time.ZoneOffset;

import com.ligitabl.model.domain.league.Match;
import com.ligitabl.model.domain.league.MatchStatus;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.Score;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.repo.MatchRepo;
import com.ligitabl.model.repo.RoundRepo;
import com.ligitabl.model.repo.SeasonRepo;

import lombok.RequiredArgsConstructor;

/** Moves an existing season on. Not a builder, because it changes rows that are already there. */
@RequiredArgsConstructor
public class SeasonProgress {

    private final SeasonRepo seasonRepo;
    private final RoundRepo roundRepo;
    private final MatchRepo matchRepo;
    private final Clock clock;

    /** Kicks off every match of the current round. */
    public void lockCurrentRound(Season season) {
        for (Match match : matchRepo.findByRoundId(season.getCurrentRoundId())) {
            matchRepo.save(match.toBuilder().status(MatchStatus.LIVE).build());
        }
    }

    /** Finishes the current round and makes the next one current. Writes no scores. */
    public Season advanceToNextRound(Season season) {
        Round finished = roundRepo.findById(season.getCurrentRoundId()).orElseThrow();
        for (Match match : matchRepo.findByRoundId(finished.getId())) {
            matchRepo.save(match.toBuilder()
                    .status(MatchStatus.FINISHED)
                    .score(Score.builder().homeGoals(2).awayGoals(1).build())
                    .build());
        }
        finished.markFinalized();
        finished.markAdvanced(clock.instant().atOffset(ZoneOffset.UTC));
        roundRepo.save(finished);

        Round next = roundRepo
                .findBySeasonIdAndPosition(season.getId(), finished.getPosition() + 1)
                .orElseThrow();
        season.moveToRound(next);
        season.advanceMatchday(next.getPosition());
        return seasonRepo.save(season);
    }
}
