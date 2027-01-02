package com.ligitabl.app.web.predictions.myseason;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import java.util.function.ToIntFunction;

import com.ligitabl.app.usecase.prediction.getmyseason.Gameweek;
import com.ligitabl.app.usecase.prediction.getmyseason.MySeason;
import com.ligitabl.app.usecase.prediction.getmyseason.TeamMisses;
import com.ligitabl.app.usecase.prediction.getmyseason.Trend;
import com.ligitabl.model.domain.prediction.HitDistribution;

/**
 * One row of bars with its averages, ready to draw.
 *
 * @param note small print after the name
 * @param earlier average over the paler bars, or over the sprint before when none are paler; null without either
 */
public record TrendRow(String name, String note, List<Bar> bars, BigDecimal earlier, BigDecimal recent) {

    /**
     * @param height percent of the row, on a scale shared with the other rows in its section
     * @param label what hovering the bar says
     * @param earlier whether it counts in the earlier average
     */
    public record Bar(double height, String label, boolean earlier) {}

    static List<TrendRow> bands(MySeason season) {
        var bands = season.bands();
        return List.of(
                band(season, "🎯 Perfect", "right place", bands.perfect(), "perfect", "perfect", null),
                band(
                        season,
                        "🤏 Close calls",
                        "1 place off",
                        bands.closeCalls(),
                        "close call",
                        "close calls",
                        HitDistribution::closeCalls),
                band(
                        season,
                        "🤷 Near misses",
                        "2–3 places off",
                        bands.nearMisses(),
                        "near miss",
                        "near misses",
                        HitDistribution::nearMisses),
                band(
                        season,
                        "😅 Big misses",
                        "4+ places off",
                        bands.bigMisses(),
                        "big miss",
                        "big misses",
                        HitDistribution::bigMisses));
    }

    static List<TrendRow> teamsByPointsLost(MySeason season, List<TeamMisses> teams) {
        return teams.stream()
                .map(team -> team(season, team, ptsLost(team.pointsLost())))
                .toList();
    }

    static List<TrendRow> teamsByPerfects(MySeason season, List<TeamMisses> teams) {
        int shown = season.gameweeks().size();
        return teams.stream()
                .map(team -> team(season, team, "perfect " + team.perfects() + " of " + shown))
                .toList();
    }

    /** @param pointsLost null for the band that loses none */
    private static TrendRow band(
            MySeason season,
            String name,
            String note,
            Trend picks,
            String one,
            String many,
            ToIntFunction<HitDistribution> pointsLost) {
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < picks.values().size(); i++) {
            int count = picks.values().get(i);
            Gameweek gameweek = season.gameweeks().get(i);
            String label = count + " " + (count == 1 ? one : many);
            labels.add(
                    pointsLost == null || count == 0
                            ? label
                            : label + " · " + ptsLost(pointsLost.applyAsInt(gameweek.pointsLost())));
        }
        return row(season, name, note, picks, season.bands().highest(), labels::get);
    }

    private static TrendRow team(MySeason season, TeamMisses team, String note) {
        List<Integer> misses = team.misses().values();
        return row(
                season,
                team.teamName(),
                note,
                team.misses(),
                season.biggestMiss(),
                i -> misses.get(i) == 0 ? "perfect" : ptsLost(misses.get(i)));
    }

    private static TrendRow row(
            MySeason season, String name, String note, Trend trend, int highest, IntFunction<String> label) {
        List<Bar> bars = new ArrayList<>();
        for (int i = 0; i < trend.values().size(); i++) {
            bars.add(new Bar(
                    highest == 0 ? 0 : trend.values().get(i) * 100.0 / highest,
                    "GW" + season.gameweeks().get(i).round() + " · " + label.apply(i),
                    i < season.split().earlierShown()));
        }
        return new TrendRow(name, note, bars, trend.earlier(), trend.recent());
    }

    private static String ptsLost(int points) {
        return points + (points == 1 ? " pt lost" : " pts lost");
    }
}
