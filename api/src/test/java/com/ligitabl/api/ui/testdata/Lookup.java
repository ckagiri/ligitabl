package com.ligitabl.api.ui.testdata;

import java.util.List;

import com.ligitabl.model.domain.contest.Entry;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.repo.EntryRepo;
import com.ligitabl.model.repo.SeasonPredictionRepo;

import lombok.RequiredArgsConstructor;

/** Reads back what the app saved: {@code the.predictionFor(player, season)}. */
@RequiredArgsConstructor
public class Lookup {

    private final SeasonPredictionRepo predictionRepo;
    private final EntryRepo entryRepo;

    public SeasonPrediction predictionFor(User user, Season season) {
        return predictionRepo.findByUserAndSeason(user.getId(), season.getId()).orElseThrow();
    }

    public List<String> savedOrderFor(User user, Season season) {
        return TeamRank.inPositionOrder(predictionFor(user, season).getCurrentRankings()).stream()
                .map(TeamRank::getCode)
                .toList();
    }

    public Entry entryFor(User user, Season season) {
        return entryRepo
                .findByUserAndContest(user.getId(), season.getMainContestId())
                .orElseThrow();
    }
}
