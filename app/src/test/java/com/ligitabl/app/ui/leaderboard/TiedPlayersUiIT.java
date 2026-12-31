package com.ligitabl.app.ui.leaderboard;

import static com.ligitabl.app.ui.pages.components.LeaderboardTable.row;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.app.ui.pages.LeaderboardPage;
import com.ligitabl.app.ui.support.AbstractUiIT;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.prediction.SeasonPrediction;

@DisplayName("Leaderboard: tied players")
class TiedPlayersUiIT extends AbstractUiIT {

    @Test
    @DisplayName("more swaps rank higher, however early the last one, and the table shows both counts")
    void moreSwapsRankHigher() {
        Season season = a.season().withCurrentRound(17).build();
        SeasonPrediction ada = swappedAgo("Ada", season, Duration.ofDays(3));
        SeasonPrediction ben = swappedAgo("Ben", season, Duration.ofHours(30));
        a.roundResult()
                .with(ada)
                .withRound(16)
                .setTotalScore(20)
                .setSwapCount(3)
                .build();
        a.roundResult()
                .with(ben)
                .withRound(16)
                .setTotalScore(20)
                .setSwapCount(2)
                .build();

        LeaderboardPage leaderboard = app.leaderboard().open();

        leaderboard.table().assertRows(row("Ada", 20), row("Ben", 20));
        leaderboard.table().assertSwaps("3", "2");
    }

    private SeasonPrediction swappedAgo(String name, Season season, Duration ago) {
        User player = a.player().setDisplayName(name).build();
        return a.prediction()
                .with(player)
                .with(season)
                .withJoinRound(1)
                .withOpeningWindowOpen()
                .withLastSwapAgo(ago)
                .build();
    }
}
