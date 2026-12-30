package com.ligitabl.app.ui.mytable;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.function.Function;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.ligitabl.app.ui.pages.MyTablePage;
import com.ligitabl.app.ui.pages.components.EditorFlags;
import com.ligitabl.app.ui.support.AbstractUiIT;
import com.ligitabl.app.ui.testdata.PredictionBuilder;
import com.ligitabl.app.ui.testdata.SeasonBuilder;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.prediction.SeasonPrediction;

/** What must hold on every version of the page, whatever its banners say. */
@DisplayName("My Table: true in every state")
class PageInvariantsUiIT extends AbstractUiIT {

    enum State {
        OPEN(true, t -> t.a.season().withCurrentRound(5)),
        LOCKED(true, t -> t.a.season()
                .withCurrentRound(t.a.round().setPosition(5).locked())),
        COMPLETED(true, t -> t.a.season()
                .withCurrentRound(t.a.round().setPosition(5).completed())),
        FINALIZED(true, t -> t.a.season()
                .withCurrentRound(t.a.round().setPosition(5).finalized())),
        SEASON_OVER(
                true, t -> t.a.season().onLastRound(t.a.round().setPosition(5).advanced())),
        OFF_SEASON(true, t -> t.a.season().offSeason()),
        PRE_SEASON(false, t -> t.a.season().preSeason(Duration.ofDays(12))),
        INACTIVE(false, t -> t.a.season().withCurrentRound(5).inactive()),
        SETUP_MODE(true, t -> t.a.season().withCurrentRound(5).inSetupMode());

        private final boolean showsRoundState;
        private final Function<PageInvariantsUiIT, SeasonBuilder> season;

        State(boolean showsRoundState, Function<PageInvariantsUiIT, SeasonBuilder> season) {
            this.showsRoundState = showsRoundState;
            this.season = season;
        }
    }

    @ParameterizedTest
    @EnumSource
    @DisplayName("joined player")
    void joined(State state) {
        Season season = state.season.apply(this).build();
        User player = a.player().build();
        PredictionBuilder builder = a.prediction().with(player).with(season);
        SeasonPrediction prediction = (state == State.PRE_SEASON
                        ? builder.withPreSeasonSetup()
                        : builder.withLastSwapAgo(Duration.ofDays(3)))
                .build();
        if (state == State.SEASON_OVER || state == State.OFF_SEASON) {
            a.roundResult().with(prediction).withRound(5).build();
        }

        assertInvariants(state, player);
    }

    @ParameterizedTest
    @EnumSource
    @DisplayName("player who hasn't joined")
    void notJoined(State state) {
        state.season.apply(this).build();

        assertInvariants(state, a.player().build());
    }

    private void assertInvariants(State state, User player) {
        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.assertExactlyOneTable();
        EditorFlags flags = myTable.editor().flags();
        assertThat(!"NONE".equals(flags.editMode()) && !flags.roundOpen())
                .as("swaps allowed in a round that isn't open: %s", flags)
                .isFalse();
        if (state.showsRoundState) {
            myTable.roundState().assertShown();
        } else {
            myTable.roundState().assertHidden();
        }
    }
}
