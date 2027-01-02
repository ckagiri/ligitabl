package com.ligitabl.app.usecase.prediction.getmyseason;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class GameweekSplitTest {

    @Test
    void averagesEachSide_toOneDecimal() {
        Trend trend = new GameweekSplit(3, 2, 5).trend(List.of(6, 5, 6, 2, 1));

        assertThat(trend.earlier()).isEqualByComparingTo("5.7");
        assertThat(trend.recent()).isEqualByComparingTo("1.5");
    }

    @Test
    void averagesGameweeksThatArentShown_butDoesntPassThemOn() {
        GameweekSplit split = new GameweekSplit(3, 2, 2);
        Trend trend = split.trend(List.of(6, 5, 6, 2, 1));

        assertThat(trend.values()).containsExactly(2, 1);
        assertThat(trend.highest()).isEqualTo(2);
        assertThat(trend.earlier()).isEqualByComparingTo("5.7");
        assertThat(split.earlierShown()).isZero();
    }

    @Test
    void hasOneAverage_withNothingEarlier() {
        Trend trend = new GameweekSplit(0, 2, 2).trend(List.of(4, 1));

        assertThat(trend.earlier()).isNull();
        assertThat(trend.recent()).isEqualByComparingTo("2.5");
    }
}
