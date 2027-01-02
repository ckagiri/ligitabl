package com.ligitabl.app.web.predictions.myseason;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.ligitabl.app.usecase.prediction.getmyseason.Gameweek;
import com.ligitabl.app.usecase.prediction.getmyseason.GameweekSplit;
import com.ligitabl.app.usecase.prediction.getmyseason.MySeason;
import com.ligitabl.app.usecase.prediction.getmyseason.SeasonRange;
import com.ligitabl.app.usecase.prediction.getmyseason.Trend;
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
    void joinsTheTwoAverages_halfwayBetweenTheirGameweeks() {
        PointsChart chart = chart("130.0", "150.0", 2, gameweek(1, 120), gameweek(2, 140), gameweek(5, 150));

        assertThat(chart.earlier()).isEqualTo(new Average(new BigDecimal("130.0"), 75, 0, 62.5));
        assertThat(chart.recent()).isEqualTo(new Average(new BigDecimal("150.0"), 25, 62.5, 100));
    }

    @Test
    void drawsBothAveragesAcrossThePlot_whenTheEarlierGameweeksAreOutOfView() {
        PointsChart chart = chart("165.5", "150.0", 0, gameweek(5, 145), gameweek(6, 155));

        assertThat(chart.earlier()).extracting(Average::from, Average::to).containsExactly(0.0, 100.0);
        assertThat(chart.recent()).extracting(Average::from, Average::to).containsExactly(0.0, 100.0);
    }

    @Test
    void stretchesTheAxisToAnAverageOutOfView() {
        assertThat(axis(chart("121.4", "172.5", 0, gameweek(5, 170), gameweek(6, 175))))
                .startsWith(120)
                .endsWith(180);
        assertThat(axis(chart("180.2", "132.5", 0, gameweek(5, 130), gameweek(6, 135))))
                .startsWith(130)
                .endsWith(190);
    }

    @Test
    void hasOneAverage_withNothingEarlier() {
        PointsChart chart = chart(gameweek(1, 150), gameweek(2, 150));

        assertThat(chart.earlier()).isNull();
        assertThat(chart.recent().at()).isEqualTo(chart.latest().y());
    }

    @Test
    void hasNoAverageOfASingleGameweek() {
        assertThat(chart(gameweek(9, 150)).recent()).isNull();
    }

    @Test
    void averagesASingleGameweek_besideEarlierOnes() {
        PointsChart chart = chart("140.0", "150.0", 0, gameweek(10, 150));

        assertThat(chart.earlier().value()).isEqualTo("140.0");
        assertThat(chart.recent().value()).isEqualTo("150.0");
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
        List<Integer> scores = Stream.of(gameweeks).map(Gameweek::score).toList();
        double average = scores.stream().mapToInt(score -> score).average().orElseThrow();
        return chart(
                List.of(gameweeks),
                new GameweekSplit(0, gameweeks.length, gameweeks.length),
                new Trend(scores, null, BigDecimal.valueOf(average)));
    }

    /** @param earlierShown how many of the gameweeks count in the earlier average; 0 when its own are out of view */
    private static PointsChart chart(String earlier, String recent, int earlierShown, Gameweek... gameweeks) {
        int recentCount = gameweeks.length - earlierShown;
        List<Gameweek> compared = new ArrayList<>(List.of(gameweeks));
        if (earlierShown == 0) {
            compared.addFirst(gameweek(1, 100));
        }
        return chart(
                compared.subList(compared.size() - gameweeks.length, compared.size()),
                compared,
                new GameweekSplit(compared.size() - recentCount, recentCount, gameweeks.length),
                new Trend(List.of(), new BigDecimal(earlier), new BigDecimal(recent)));
    }

    private static PointsChart chart(List<Gameweek> gameweeks, GameweekSplit split, Trend points) {
        return chart(gameweeks, gameweeks, split, points);
    }

    private static PointsChart chart(List<Gameweek> shown, List<Gameweek> compared, GameweekSplit split, Trend points) {
        return PointsChart.of(new MySeason(
                200, new SeasonRange(List.of(), null, null), shown, compared, split, points, null, List.of()));
    }

    private static Gameweek gameweek(int round, int score) {
        return new Gameweek(round, score, new HitDistribution(5, 4, 5, 6), new HitDistribution(0, 4, 12, 34));
    }
}
