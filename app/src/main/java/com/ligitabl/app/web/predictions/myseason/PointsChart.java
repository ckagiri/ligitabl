package com.ligitabl.app.web.predictions.myseason;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import com.ligitabl.app.usecase.prediction.getmyseason.Gameweek;
import com.ligitabl.app.usecase.prediction.getmyseason.MySeason;
import com.ligitabl.model.domain.prediction.ScoreTier;

/**
 * Where everything on the points line goes, in percent of the plot: x from the left, y from the top.
 * The axis covers the player's own range rather than starting at zero, or the ups and downs would
 * flatten out. An average of gameweeks that aren't in view runs the full width, as does the other one.
 *
 * @param path SVG path data; it breaks where a gameweek is missing
 * @param earlier null with nothing to set the recent gameweeks against
 * @param recent null when there is only one gameweek to average, where it is just that score
 */
public record PointsChart(
        List<Point> points, List<Tick> scores, List<Tick> rounds, String path, Average earlier, Average recent) {

    private static final int STEP = 10;
    private static final int MIN_RANGE = 40;
    private static final int MAX_SCORE_TICKS = 6;
    private static final int MAX_ROUND_TICKS = 9;

    public record Point(
            int round,
            int score,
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
     * @param at from the top
     * @param from where the line starts, from the left
     * @param to where it ends, from the left
     */
    public record Average(BigDecimal value, double at, double from, double to) {}

    /** @param season with at least one gameweek */
    static PointsChart of(MySeason season) {
        List<Gameweek> gameweeks = season.gameweeks();
        Axis scoreAxis = Axis.covering(season);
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
        int earlierShown = season.split().earlierShown();
        // Halfway between the two gameweeks, so a sprint with only one still gets a line.
        double join = earlierShown == 0
                ? 0
                : (points.get(earlierShown - 1).x() + points.get(earlierShown).x()) / 2;
        BigDecimal earlier = season.points().earlier();
        BigDecimal recent = season.points().recent();
        return new PointsChart(
                points,
                scoreAxis.ticks(),
                roundTicks(firstRound, lastRound),
                path.toString(),
                earlier == null
                        ? null
                        : new Average(earlier, scoreAxis.yOf(earlier.doubleValue()), 0, earlierShown == 0 ? 100 : join),
                season.compared().size() == 1
                        ? null
                        : new Average(recent, scoreAxis.yOf(recent.doubleValue()), join, 100));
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

        /** Takes in the averages too: one can be of gameweeks that aren't in view. */
        static Axis covering(MySeason season) {
            int ceiling = roundUp(season.maxScore());
            double[] drawn = DoubleStream.concat(
                            season.gameweeks().stream().mapToDouble(Gameweek::score),
                            Stream.of(season.points().earlier(), season.points().recent())
                                    .filter(Objects::nonNull)
                                    .mapToDouble(BigDecimal::doubleValue))
                    .toArray();
            int from = (int) DoubleStream.of(drawn).min().orElse(0) / STEP * STEP;
            int to = roundUp((int) Math.ceil(DoubleStream.of(drawn).max().orElse(0)));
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
