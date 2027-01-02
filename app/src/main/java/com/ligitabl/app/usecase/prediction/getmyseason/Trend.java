package com.ligitabl.app.usecase.prediction.getmyseason;

import java.math.BigDecimal;
import java.util.List;

/**
 * One measure, gameweek by gameweek, with its averages to one decimal, as shown.
 *
 * @param values one per gameweek shown, oldest first
 * @param earlier average over the earlier gameweeks, shown or not; null when there is no comparison
 * @param recent average over the recent gameweeks
 * @see GameweekSplit
 */
public record Trend(List<Integer> values, BigDecimal earlier, BigDecimal recent) {

    public Trend {
        values = List.copyOf(values);
    }

    public int highest() {
        return values.stream().mapToInt(Integer::intValue).max().orElse(0);
    }
}
