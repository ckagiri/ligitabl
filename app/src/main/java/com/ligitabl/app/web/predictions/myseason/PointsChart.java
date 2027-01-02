package com.ligitabl.app.web.predictions.myseason;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;

import com.ligitabl.app.usecase.prediction.getmyseason.Gameweek;
import com.ligitabl.model.domain.prediction.ScoreTier;

/**
 * Where everything on the points line goes, in percent of the plot: x from the left, y from the top.
 * The axis covers the player's own range rather than starting at zero, or the ups and downs would
 * flatten out.
 *
 * @param path SVG path data; it breaks where a gameweek is missing
 * @param average null for a single gameweek, where it is just that score
 */
public record PointsChart(List<Point> points, List<Tick> scores, List<Tick> rounds, String path, Average average) {

    private static final int STEP = 10;
    private static final int MIN_RANGE = 40;
    private static final int MAX_SCORE_TICKS = 6;
    private static final int MAX_ROUND_TICKS = 9;

    /** @param change points against the gameweek before; null without one */
    public record Point(
            int round,
            int score,
            Integer change,
            String emoji,
            String grade,
            int perfect,
            int closeCalls,
            int nearMisses,
            int bigMisses,
            double x,
            double y) {}

    public record Tick(int value, double at) {}

    /**
     * @param value to the nearest point
     * @param at where the unrounded average goes
     */
    public record Average(int value, double at) {}

    /** @param gameweeks at least one, in round order */
    static PointsChart of(List<Gameweek> gameweeks, int maxScore) {
        Axis scoreAxis = Axis.covering(gameweeks, maxScore);
        int firstRound = gameweeks.getFirst().round();
        int lastRound = gameweeks.getLast().round();

        List<Point> points = new ArrayList<>();
        StringBuilder path = new StringBuilder();
        Gameweek previous = null;
        for (Gameweek gameweek : gameweeks) {
            boolean follows = previous != null && previous.round() == gameweek.round() - 1;
            double x = xOf(gameweek.round(), firstRound, lastRound);
            double y = scoreAxis.yOf(gameweek.score());
            ScoreTier tier = ScoreTier.forScore(gameweek.score());
            points.add(new Point(
                    gameweek.round(),
                    gameweek.score(),
                    gameweek.change(),
                    tier.getEmoji(),
                    tier.getLetter(),
                    gameweek.picks().perfect(),
                    gameweek.picks().closeCalls(),
                    gameweek.picks().nearMisses(),
                    gameweek.picks().bigMisses(),
                    x,
                    y));
            path.append(String.format(Locale.ROOT, "%s%.2f %.2f", follows ? "L" : "M", x, y));
            previous = gameweek;
        }
        return new PointsChart(
                points,
                scoreAxis.ticks(),
                roundTicks(firstRound, lastRound),
                path.toString(),
                average(gameweeks, scoreAxis));
    }

    private static Average average(List<Gameweek> gameweeks, Axis scoreAxis) {
        if (gameweeks.size() == 1) {
            return null;
        }
        double average = gameweeks.stream().mapToInt(Gameweek::score).average().orElseThrow();
        return new Average((int) Math.round(average), scoreAxis.yOf(average));
    }

    public Point latest() {
        return points.getLast();
    }

    /** The highest score, the most recent one on a tie. */
    public Point best() {
        return points.stream()
                .max(Comparator.comparingInt(Point::score).thenComparingInt(Point::round))
                .orElseThrow();
    }

    private static double xOf(int round, int first, int last) {
        return first == last ? 50 : percent(round - first, last - first);
    }

    private static List<Tick> roundTicks(int first, int last) {
        int step = Math.ceilDiv(last - first + 1, MAX_ROUND_TICKS);
        // The latest round always gets a label, so a round number right beside it gives way.
        return IntStream.rangeClosed(first, last)
                .filter(round -> round == last || (round % step == 0 && last - round > step / 2))
                .mapToObj(round -> new Tick(round, xOf(round, first, last)))
                .toList();
    }

    private static double percent(double part, int whole) {
        return Math.round(part * 10_000.0 / whole) / 100.0;
    }

    private record Axis(int from, int to) {

        static Axis covering(List<Gameweek> gameweeks, int maxScore) {
            int ceiling = roundUp(maxScore);
            int from = gameweeks.stream().mapToInt(Gameweek::score).min().orElse(0) / STEP * STEP;
            int to = roundUp(gameweeks.stream().mapToInt(Gameweek::score).max().orElse(0));
            while (to - from < MIN_RANGE && (to < ceiling || from > 0)) {
                if (to < ceiling) {
                    to += STEP;
                }
                if (to - from < MIN_RANGE && from > 0) {
                    from -= STEP;
                }
            }
            return new Axis(from, Math.max(to, from + STEP));
        }

        double yOf(double score) {
            return 100 - percent(score - from, to - from);
        }

        List<Tick> ticks() {
            int step = STEP * Math.ceilDiv((to - from) / STEP, MAX_SCORE_TICKS - 1);
            return IntStream.iterate(from, score -> score <= to, score -> score + step)
                    .mapToObj(score -> new Tick(score, yOf(score)))
                    .toList();
        }

        private static int roundUp(int score) {
            return Math.ceilDiv(score, STEP) * STEP;
        }
    }
}
