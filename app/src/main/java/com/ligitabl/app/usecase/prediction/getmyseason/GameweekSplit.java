package com.ligitabl.app.usecase.prediction.getmyseason;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * How many of the compared gameweeks fall in each average.
 *
 * @param earlier 0 when there is nothing to set the recent ones against
 * @param shown how many are in view, always the latest: an average can reach back further
 * @see SeasonRange
 */
public record GameweekSplit(int earlier, int recent, int shown) {

    public boolean isComparable() {
        return earlier > 0;
    }

    /** How many of the gameweeks shown count in the earlier average. */
    public int earlierShown() {
        return shown - recent;
    }

    /** @param values one per compared gameweek, oldest first */
    Trend trend(List<Integer> values) {
        return new Trend(
                values.subList(values.size() - shown, values.size()),
                isComparable() ? average(values.subList(0, earlier)) : null,
                average(values.subList(earlier, earlier + recent)));
    }

    private static BigDecimal average(List<Integer> values) {
        int sum = values.stream().mapToInt(Integer::intValue).sum();
        return BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(values.size()), 1, RoundingMode.HALF_UP);
    }
}
