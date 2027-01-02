package com.ligitabl.app.web.predictions.myseason;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.ligitabl.app.usecase.prediction.getmyseason.Gameweek;
import com.ligitabl.app.web.predictions.myseason.PointsChart.Average;
import com.ligitabl.app.web.predictions.myseason.PointsChart.Tick;
import com.ligitabl.model.domain.prediction.HitDistribution;

class PointsChartTest {

    @Test
    void joinsGameweeksAcrossThePlot() {
        PointsChart chart = chart(gameweek(1, 120), gameweek(2, 160), gameweek(3, 140));

        assertThat(chart.path()).isEqualTo("M0.00 100.00L50.00 0.00L100.00 50.00");
        assertThat(chart.latest().grade()).isEqualTo("D+");
        assertThat(chart.best().round()).isEqualTo(2);
    }

    @Test
    void breaksTheLineAtAMissingGameweek() {
        PointsChart chart = chart(gameweek(1, 120), gameweek(3, 160), gameweek(5, 140));

        assertThat(chart.path()).isEqualTo("M0.00 100.00M50.00 0.00M100.00 50.00");
    }

    @Test
    void centresASingleGameweek() {
        PointsChart chart = chart(gameweek(9, 150));

        assertThat(chart.latest().x()).isEqualTo(50);
        assertThat(chart.latest().y()).isBetween(1.0, 99.0);
        assertThat(chart.rounds()).containsExactly(new Tick(9, 50));
    }

    @Test
    void keepsSmallChangesSmall_byNeverZoomingInPastFortyPoints() {
        PointsChart chart = chart(gameweek(1, 150), gameweek(2, 152));

        assertThat(axis(chart)).startsWith(140).endsWith(180);
    }

    @Test
    void stopsTheAxisAtTheHighestPossibleScore() {
        PointsChart chart = chart(gameweek(1, 196), gameweek(2, 200));

        assertThat(axis(chart)).startsWith(160).endsWith(200);
    }

    @Test
    void averagesTheGameweeksPlayed_drawnUnrounded() {
        PointsChart chart = chart(gameweek(1, 120), gameweek(2, 160), gameweek(4, 141));

        assertThat(chart.average()).isEqualTo(new Average(140, 49.17));
    }

    @Test
    void drawsTheAverageThroughTheLine_whenEveryScoreIsTheSame() {
        PointsChart chart = chart(gameweek(1, 150), gameweek(2, 150));

        assertThat(chart.average()).isEqualTo(new Average(150, chart.latest().y()));
    }

    @Test
    void hasNoAverageOfASingleGameweek() {
        assertThat(chart(gameweek(9, 150)).average()).isNull();
    }

    @Test
    void labelsAFewGameweeks_alwaysTheLatest() {
        assertThat(labelledRounds(8)).containsExactly(1, 2, 3, 4, 5, 6, 7, 8);
        assertThat(labelledRounds(37)).containsExactly(5, 10, 15, 20, 25, 30, 37);
        assertThat(labelledRounds(38)).containsExactly(5, 10, 15, 20, 25, 30, 35, 38);
    }

    private static List<Integer> labelledRounds(int count) {
        PointsChart chart = chart(IntStream.rangeClosed(1, count)
                .mapToObj(round -> gameweek(round, 150))
                .toArray(Gameweek[]::new));
        return chart.rounds().stream().map(Tick::value).toList();
    }

    private static List<Integer> axis(PointsChart chart) {
        return chart.scores().stream().map(Tick::value).toList();
    }

    private static PointsChart chart(Gameweek... gameweeks) {
        return PointsChart.of(List.of(gameweeks), 200);
    }

    private static Gameweek gameweek(int round, int score) {
        return new Gameweek(round, score, null, new HitDistribution(5, 4, 5, 6), new HitDistribution(0, 4, 12, 34));
    }
}
