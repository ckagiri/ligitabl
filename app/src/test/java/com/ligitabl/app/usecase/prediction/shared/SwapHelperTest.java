package com.ligitabl.app.usecase.prediction.shared;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.SeasonPrediction;

class SwapHelperTest {

    private final SwapHelper swapHelper = new SwapHelper(null, null, null, null, null, null);

    private final SeasonPrediction prediction = SeasonPrediction.builder()
            .initialRankings(null)
            .currentRankings(List.of(TeamRank.of("ARS", 1), TeamRank.of("LIV", 2)))
            .build();

    @Test
    void validCodesComeFromTheSeason() {
        Season season =
                Season.builder().initialRankings(List.of(TeamRank.of("MCI", 1))).build();

        assertThat(swapHelper.resolveValidCodes(season, prediction)).containsExactly("MCI");
    }

    @Test
    void validCodesFallBackToTheCurrentTableWhenTheSeasonHasNone() {
        Season season = Season.builder().build();

        assertThat(swapHelper.resolveValidCodes(season, prediction)).containsExactlyInAnyOrder("ARS", "LIV");
        assertThat(swapHelper.resolveValidCodes(season, null)).isEmpty();
    }
}
