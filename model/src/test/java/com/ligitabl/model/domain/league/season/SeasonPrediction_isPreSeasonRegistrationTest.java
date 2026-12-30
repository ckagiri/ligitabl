package com.ligitabl.model.domain.league.season;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.SeasonPrediction;

class SeasonPrediction_isPreSeasonRegistrationTest {

    @Test
    void rankingsRoundZero_returnsTrue() {
        assertThat(prediction(0).isPreSeasonRegistration()).isTrue();
    }

    @Test
    void rankingsRoundNonZero_returnsFalse() {
        assertThat(prediction(1).isPreSeasonRegistration()).isFalse();
        assertThat(prediction(5).isPreSeasonRegistration()).isFalse();
    }

    private SeasonPrediction prediction(int rankingsRound) {
        return SeasonPrediction.builder()
                .userId(UUID.randomUUID())
                .seasonId(UUID.randomUUID())
                .currentRankings(List.of(TeamRank.of("ARS", 1)))
                .rankingsRound(rankingsRound)
                .build();
    }
}
