package com.ligitabl.app.web.predictions.myseason;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.ligitabl.app.usecase.prediction.getmyseason.Bands;
import com.ligitabl.app.usecase.prediction.getmyseason.Gameweek;
import com.ligitabl.app.usecase.prediction.getmyseason.GameweekSplit;
import com.ligitabl.app.usecase.prediction.getmyseason.MySeason;
import com.ligitabl.app.usecase.prediction.getmyseason.SeasonRange;
import com.ligitabl.app.usecase.prediction.getmyseason.TeamMisses;
import com.ligitabl.app.usecase.prediction.getmyseason.Trend;
import com.ligitabl.app.web.predictions.myseason.TrendRow.Bar;
import com.ligitabl.model.domain.prediction.HitDistribution;

/** Gameweeks 4 and 5, one in each average. */
class TrendRowTest {

    private static final TeamMisses UNITED = new TeamMisses("Man Utd", trend(10, 1), 11, 0);
    private static final TeamMisses ARSENAL = new TeamMisses("Arsenal", trend(4, 0), 4, 1);

    private static final Gameweek GW4 =
            new Gameweek(4, 150, new HitDistribution(4, 1, 0, 2), new HitDistribution(0, 1, 0, 14));
    private static final Gameweek GW5 =
            new Gameweek(5, 190, new HitDistribution(1, 3, 2, 1), new HitDistribution(0, 3, 5, 4));

    private static final MySeason SEASON = new MySeason(
            200,
            new SeasonRange(List.of(), null, null),
            List.of(GW4, GW5),
            List.of(GW4, GW5),
            new GameweekSplit(1, 1, 2),
            trend(150, 190),
            new Bands(trend(4, 1), trend(1, 3), trend(0, 2), trend(2, 1)),
            List.of(UNITED, ARSENAL));

    @Test
    void labelsABandWithItsPicksAndThePointsTheyLost() {
        assertThat(TrendRow.bands(SEASON))
                .extracting(row -> row.bars().stream().map(Bar::label).toList())
                .containsExactly(
                        List.of("GW4 · 4 perfect", "GW5 · 1 perfect"),
                        List.of("GW4 · 1 close call · 1 pt lost", "GW5 · 3 close calls · 3 pts lost"),
                        List.of("GW4 · 0 near misses", "GW5 · 2 near misses · 5 pts lost"),
                        List.of("GW4 · 2 big misses · 14 pts lost", "GW5 · 1 big miss · 4 pts lost"));
    }

    @Test
    void labelsATeamWithThePointsItLost() {
        List<TrendRow> rows = TrendRow.teamsByPointsLost(SEASON, SEASON.teams());

        assertThat(rows).extracting(TrendRow::note).containsExactly("11 pts lost", "4 pts lost");
        assertThat(rows.getFirst().bars())
                .containsExactly(new Bar(100, "GW4 · 10 pts lost", true), new Bar(10, "GW5 · 1 pt lost", false));
        assertThat(rows.getLast().bars())
                .containsExactly(new Bar(40, "GW4 · 4 pts lost", true), new Bar(0, "GW5 · perfect", false));
    }

    @Test
    void drawsOnlyTheGameweekShown_whenTheEarlierAverageIsOutsideTheRange() {
        MySeason sprint = new MySeason(
                200,
                new SeasonRange(List.of(), null, null),
                List.of(GW5),
                List.of(GW4, GW5),
                new GameweekSplit(1, 1, 1),
                trend(190),
                new Bands(trend(1), trend(3), trend(2), trend(1)),
                List.of());

        TrendRow perfect = TrendRow.bands(sprint).getFirst();

        assertThat(perfect.bars()).containsExactly(new Bar(100 / 3.0, "GW5 · 1 perfect", false));
        assertThat(perfect.earlier()).isEqualTo(BigDecimal.ONE);
    }

    @Test
    void countsPerfectsOutOfTheGameweeksShown() {
        assertThat(TrendRow.teamsByPerfects(SEASON, List.of(ARSENAL)))
                .extracting(TrendRow::note)
                .containsExactly("perfect 1 of 2");
    }

    private static Trend trend(int... values) {
        return new Trend(Arrays.stream(values).boxed().toList(), BigDecimal.ONE, BigDecimal.ONE);
    }
}
