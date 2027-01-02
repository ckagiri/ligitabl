package com.ligitabl.app.usecase.prediction.getmyseason;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * How many of the compared gameweeks fall in each average.
 *
 * @param earlier 0 when there is nothing to set the recent ones against
 * @see SeasonRange
 */
public record GameweekSplit(int earlier, int recent) {

    public boolean isComparable() {
        return earlier > 0;
    }

    /** @param values one per compared gameweek, oldest first */
    Trend trend(List<Integer> values) {
        return new Trend(
                values,
                isComparable() ? average(values.subList(0, earlier)) : null,
                average(values.subList(earlier, earlier + recent)));
    }

    private static BigDecimal average(List<Integer> values) {
        int sum = values.stream().mapToInt(Integer::intValue).sum();
        return BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(values.size()), 1, RoundingMode.HALF_UP);
    }
}
