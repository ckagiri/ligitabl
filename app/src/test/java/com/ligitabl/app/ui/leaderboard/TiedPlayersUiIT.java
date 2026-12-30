package com.ligitabl.app.ui.leaderboard;

import static com.ligitabl.app.ui.pages.components.LeaderboardTable.row;

import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.app.ui.pages.LeaderboardPage;
import com.ligitabl.app.ui.support.AbstractUiIT;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.prediction.SeasonPrediction;

@DisplayName("Leaderboard: tied players")
class TiedPlayersUiIT extends AbstractUiIT {

    /** The page shows the date only, in the server's zone. */
    private static final DateTimeFormatter SHOWN =
            DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH).withZone(ZoneId.systemDefault());

    @Test
    @DisplayName("the later last swap ranks higher, and the table shows both dates")
    void laterLastSwapRanksHigher() {
        Season season = a.season().withCurrentRound(17).build();
        SeasonPrediction ada = swappedAgo("Ada", season, Duration.ofHours(30));
        SeasonPrediction ben = swappedAgo("Ben", season, Duration.ofDays(3));
        a.roundResult().with(ada).withRound(16).setTotalScore(20).build();
        a.roundResult().with(ben).withRound(16).setTotalScore(20).build();

        LeaderboardPage leaderboard = app.leaderboard().open();

        leaderboard.table().assertRows(row("Ada", 20), row("Ben", 20));
        leaderboard.table().assertLastSwaps(SHOWN.format(ada.getLastSwapAt()), SHOWN.format(ben.getLastSwapAt()));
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
