package com.ligitabl.app.web.admin;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class EngagementInfoTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        // case,                            total, current, swaps, acted, indicator, eligible
        "no prediction,                         0, false,   0,     false, 🚩,        true",
        "prediction the app created,            1, true,    0,     false, 🚩,        true",
        "table changed with no swap recorded,   1, true,    0,     true,  '',        false",
        "swaps only in the history,             1, true,    2,     false, '',        false",
        "played before and idle now,            1, false,   0,     false, 👀,        false",
        "played before and joined by the app,   2, true,    0,     false, 👀,        false",
        "played before and active now,          2, true,    3,     true,  '',        false",
    })
    void indicatorAndDeleteEligibility(
            String name,
            int total,
            boolean hasCurrent,
            int currentSwaps,
            boolean acted,
            String indicator,
            boolean eligible) {
        var engagement = new EngagementInfo(total, hasCurrent, currentSwaps, currentSwaps, acted);

        assertThat(engagement.indicator()).isEqualTo(indicator);
        assertThat(engagement.eligibleForDelete()).isEqualTo(eligible);
    }
}
