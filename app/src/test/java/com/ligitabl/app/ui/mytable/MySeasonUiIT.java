package com.ligitabl.app.ui.mytable;

import static com.ligitabl.app.ui.testdata.Teams.ARS;
import static com.ligitabl.app.ui.testdata.Teams.AVL;
import static com.ligitabl.app.ui.testdata.Teams.CHE;
import static com.ligitabl.app.ui.testdata.Teams.EVE;
import static com.ligitabl.app.ui.testdata.Teams.LIV;
import static com.ligitabl.app.ui.testdata.Teams.MCI;
import static com.ligitabl.app.ui.testdata.Teams.NEW;
import static com.ligitabl.app.ui.testdata.Teams.TOT;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.app.ui.pages.MySeasonPage;
import com.ligitabl.app.ui.support.AbstractUiIT;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.prediction.SeasonPrediction;

@DisplayName("My Season: charts of a player's gameweeks")
class MySeasonUiIT extends AbstractUiIT {

    @Test
    @DisplayName("opens from My Table and from the More menu")
    void opensFromBothLinks() {
        User player = playedGameweeks(3);

        app.loginAs(player).myTable().open();
        app.mySeason().openFromMyTable().assertOpen();

        app.myTable().open();
        app.mySeason().openFromMoreMenu().assertOpen();
    }

    @Test
    @DisplayName("hovering labels a gameweek, selecting it changes the summary")
    void picksAGameweek() {
        User player = playedGameweeks(6);

        MySeasonPage mySeason = app.loginAs(player).mySeason().open();
        mySeason.assertSelected("GW6", "166");

        mySeason.hoverGameweek(2).assertPointLabel("GW2 162 pts");
        mySeason.assertSelected("GW6", "166");

        mySeason.selectGameweek(2).assertSelected("GW2", "162");
        mySeason.assertSelectedGrade("😌 C+");
        mySeason.stepBack().assertSelected("GW1", "161");
    }

    @Test
    @DisplayName("lists every gameweek's points and picks as numbers")
    void listsTheNumbers() {
        MySeasonPage mySeason = app.loginAs(playedGameweeks(6)).mySeason().open();

        mySeason.seeTheNumbers()
                .assertNumbers("GW", "Points", "🎯Perfect", "🤏Close calls", "🤷Near misses", "😅Big misses");
        mySeason.assertNumbersRow(2, "2", "162", "6", "0", "0", "2");
    }

    @Test
    @DisplayName("sets the latest sprint against the gameweeks before it, team by team")
    void comparesTeams() {
        MySeasonPage mySeason = app.loginAs(playedGameweeks(8)).mySeason().open();

        mySeason.assertAverageColumns("GW1–4", "GW5–8");
        mySeason.assertCostliestTeams(4);
        mySeason.assertBestKnownTeams(4);
        mySeason.assertRow("costliest-teams", EVE, "28 pts lost", "7.0", "0.0");
        mySeason.assertRow("best-known-teams", LIV, "perfect 8 of 8");

        mySeason.showAllTeams(8).assertAllTeams(8);
    }

    @Test
    @DisplayName("opens on the last two sprints, and tapping either shows it alone")
    void opensOnTheLastTwoSprints() {
        MySeasonPage mySeason = app.loginAs(playedGameweeks(18)).mySeason().open();

        mySeason.assertRange(10, 19);
        mySeason.assertLit(null);
        mySeason.assertPartOfRange("S3", "S4");
        mySeason.assertGameweeksDrawn(9);
        mySeason.assertAverageColumns("GW10–14", "GW15–18");
        mySeason.assertAveragePoints("S3 172.0", "S4 176.5");

        mySeason.show("S4").assertLit("S4");
        mySeason.assertPartOfRange();
        mySeason.assertGameweeksDrawn(4);

        mySeason.goBack().assertPartOfRange("S3", "S4");
    }

    @Test
    @DisplayName("shows the season, one sprint, or several from one boundary to another")
    void picksARange() {
        MySeasonPage mySeason = app.loginAs(playedGameweeks(18)).mySeason().open();
        mySeason.show("Season").assertRange(1, 19);
        mySeason.assertLit("Season");
        mySeason.assertPartOfRange();
        mySeason.assertGameweeksDrawn(18);
        mySeason.assertAveragePoints("S1–S3 167.5", "S4 176.5");
        mySeason.assertRangeChoices(
                new String[] {"GW1", "GW5", "GW10", "GW15"}, new String[] {"GW4", "GW9", "GW14", "GW19"});

        mySeason.show("S2").assertLit("S2");
        mySeason.assertRange(5, 9);
        mySeason.assertGameweeksDrawn(5);
        mySeason.assertAveragePoints("S1 162.5", "S2 167.0");
        mySeason.assertSelected("GW9", "169");
        mySeason.assertAverageColumns("GW1–4", "GW5–9");
        mySeason.assertRow("costliest-teams", EVE, "35 pts lost");

        mySeason.goBack().assertLit("Season");
        mySeason.show("S2");

        mySeason.to(19).assertRange(5, 19);
        mySeason.assertLit(null);
        mySeason.assertPartOfRange("S2", "S3", "S4");
        mySeason.assertGameweeksDrawn(14);
        mySeason.assertAverageColumns("GW5–14", "GW15–18");

        mySeason.goBack().assertRange(5, 9);
        mySeason.assertLit("S2");

        mySeason.show("S3").assertGameweeksDrawn(5);
        mySeason.assertAverageColumns("GW5–9", "GW10–14");

        mySeason.show("S1").assertAverageColumns("GW1–4");
        mySeason.assertAveragePoints("S1 162.5");

        mySeason.show("Season").assertRange(1, 19);
    }

    @Test
    @DisplayName("a From after To, or a To before From, moves the other one along")
    void keepsTheRangeInOrder() {
        MySeasonPage mySeason = app.loginAs(playedGameweeks(18)).mySeason().open();

        mySeason.show("S1").from(10).assertRange(10, 14);
        mySeason.to(4).assertRange(1, 4);
    }

    @Test
    @DisplayName("has nothing to pick during the first sprint")
    void firstSprint() {
        MySeasonPage mySeason = app.loginAs(playedGameweeks(3)).mySeason().open();

        mySeason.assertNoRangePicker();
        mySeason.assertAverageColumns("GW1–3");
        mySeason.assertAveragePoints("GW1–3 162.0");
    }

    @Test
    @DisplayName("hovering a small bar says what the gameweek cost")
    void labelsBars() {
        MySeasonPage mySeason = app.loginAs(playedGameweeks(8)).mySeason().open();

        mySeason.assertEveryBandColoured();
        mySeason.assertRow("bands", "Perfect", "right place");
        mySeason.assertRow("bands", "Close calls", "1 place off");
        mySeason.assertRow("bands", "Near misses", "2–3 places off");
        mySeason.assertRow("bands", "Big misses", "4+ places off");
        mySeason.assertBarLabel("bands", "Big misses", 2, "GW2 · 2 big misses · 14 pts lost");
        mySeason.assertBarLabel("bands", "Perfect", 8, "GW8 · 8 perfect");
        mySeason.assertBarLabel("costliest-teams", EVE, 4, "GW4 · 7 pts lost");
        mySeason.assertBarLabel("costliest-teams", EVE, 5, "GW5 · perfect");
    }

    @Test
    @DisplayName("nothing scored yet: says when the charts will appear")
    void nothingScored() {
        Season season = a.season().withCurrentRound(5).build();
        User player = a.player().build();
        a.prediction().with(player).with(season).build();

        app.loginAs(player).mySeason().open().assertNothingScored();
    }

    @Test
    @DisplayName("fits a narrow phone at the end of the season")
    void fitsAPhone() {
        User player = playedGameweeks(37);

        MySeasonPage mySeason = app.loginAs(player).onPhone().mySeason().open();

        mySeason.assertNoSidewaysScroll();
        mySeason.show("Season").assertNoSidewaysScroll();
        mySeason.seeTheNumbers().assertNoSidewaysScroll();
        mySeason.assertBarLabel("bands", "Big misses", 1, "GW1 · 2 big misses · 14 pts lost");
        mySeason.assertNoSidewaysScroll();
        mySeason.showAllTeams(8).assertNoSidewaysScroll();
    }

    /** The first half with Man City and Everton the wrong way round, the rest in the right order. */
    private User playedGameweeks(int count) {
        Season season = a.season().withCurrentRound(count + 1).build();
        User player = a.player().build();
        SeasonPrediction swapped = a.prediction()
                .with(player)
                .with(season)
                .withJoinRound(1)
                .withRankings(EVE, ARS, LIV, CHE, TOT, NEW, AVL, MCI)
                .build();
        SeasonPrediction corrected =
                swapped.toBuilder().currentRankings(season.getInitialRankings()).build();
        for (int round = 1; round <= count; round++) {
            a.roundResult()
                    .with(round <= count / 2 ? swapped : corrected)
                    .withRound(round)
                    .setTotalScore(160 + round % 30)
                    .build();
        }
        return player;
    }
}
