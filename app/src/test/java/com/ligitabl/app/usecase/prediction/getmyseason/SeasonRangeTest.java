package com.ligitabl.app.usecase.prediction.getmyseason;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.ligitabl.model.domain.league.CompetitionPhaseFixtures;
import com.ligitabl.model.domain.league.RoundSpan;

/** Everything here is after gameweek 18, part-way through S4 (15-19). */
class SeasonRangeTest {

    private static final int LATEST = 18;
    private static final List<RoundSpan> SPRINTS = sprints("S1", "S2", "S3", "S4");

    @ParameterizedTest(name = "{0} to {1}: shows {2}, {3} against {4}")
    @CsvSource(
            nullValues = "-",
            value = {
                "-, -, 10-18, 10-14, 15-18",
                "1, 19, 1-18, 1-14, 15-18",
                "5, 19, 5-18, 5-14, 15-18",
                "5, 14, 5-14, 5-9, 10-14",
                "15, 19, 15-18, 10-14, 15-18",
                "10, 14, 10-14, 5-9, 10-14",
                "5, 9, 5-9, 1-4, 5-9",
                "1, 4, 1-4, -, 1-4",
            })
    void splitsWhereTheLastSprintStarts(Integer from, Integer to, String shown, String earlier, String recent) {
        SeasonRange range = SeasonRange.of(SPRINTS, from, to);

        assertThat(rounds(range::shows)).isEqualTo(shown);
        assertThat(rounds(round -> range.compares(round) && range.isEarlier(round)))
                .isEqualTo(earlier);
        assertThat(rounds(round -> range.compares(round) && !range.isEarlier(round)))
                .isEqualTo(recent);
    }

    @ParameterizedTest(name = "{0} to {1} is {2} to {3}")
    @CsvSource(
            nullValues = "-",
            value = {"6, 11, S2, S3", "12, 12, S3, S3", "10, -, S3, S4", "-, 9, S1, S2", "-5, 99, S1, S4"})
    void widensToWholeSprints(Integer from, Integer to, String first, String last) {
        SeasonRange range = SeasonRange.of(SPRINTS, from, to);

        assertThat(range.first().getCode()).isEqualTo(first);
        assertThat(range.last().getCode()).isEqualTo(last);
    }

    @ParameterizedTest(name = "{0} to {1}")
    @CsvSource({"12, 3", "20, 24", "-4, 0"})
    void showsTheLastTwoSprints_forARangeWithNothingInIt(int from, int to) {
        assertThat(SeasonRange.of(SPRINTS, from, to)).isEqualTo(SeasonRange.of(SPRINTS, null, null));
    }

    @Test
    void opensOnTheLastTwoSprintsScored_whenThePlayerMissedOne() {
        SeasonRange range = SeasonRange.of(sprints("S1", "S2", "S4"), null, null);

        assertThat(range.first().getCode()).isEqualTo("S2");
        assertThat(range.last().getCode()).isEqualTo("S4");
    }

    @Test
    void opensOnTheSeason_withTwoSprints() {
        assertThat(SeasonRange.of(sprints("S1", "S2"), null, null).isSeason()).isTrue();
    }

    @Test
    void comparesASprintWithTheLastOneScored_whenTheOneBeforeWasMissed() {
        SeasonRange range = SeasonRange.of(sprints("S1", "S3"), 10, 14);

        assertThat(rounds(round -> range.compares(round) && range.isEarlier(round)))
                .isEqualTo("1-4");
    }

    @Test
    void marksTheSprintOnItsOwn() {
        RoundSpan s2 = SPRINTS.get(1);

        assertThat(SeasonRange.of(SPRINTS, 5, 9).isOnly(s2)).isTrue();
        assertThat(SeasonRange.of(SPRINTS, 5, 14).isOnly(s2)).isFalse();
        assertThat(SeasonRange.of(SPRINTS, 1, 19).isOnly(s2)).isFalse();
    }

    @Test
    void marksEachSprintInARange_butNotOneOnItsOwnOrTheWholeSeason() {
        assertThat(SPRINTS.stream()
                        .filter(SeasonRange.of(SPRINTS, 5, 14)::isOneOfSeveral)
                        .map(RoundSpan::getCode))
                .containsExactly("S2", "S3");
        assertThat(SPRINTS).noneMatch(SeasonRange.of(SPRINTS, 5, 9)::isOneOfSeveral);
        assertThat(SPRINTS).noneMatch(SeasonRange.of(SPRINTS, 1, 19)::isOneOfSeveral);
    }

    @Test
    void offersNoChoice_inTheFirstSprint() {
        SeasonRange range = SeasonRange.of(sprints("S1"), null, null);

        assertThat(range.hasChoice()).isFalse();
        assertThat(range.isSeason()).isTrue();
        assertThat(range.isEarlier(2)).isFalse();
    }

    @Test
    void showsTheSeasonAsOneAverage_withoutSprints() {
        SeasonRange range = SeasonRange.of(List.of(), 5, 9);

        assertThat(range.hasChoice()).isFalse();
        assertThat(rounds(range::compares)).isEqualTo("1-18");
        assertThat(range.isEarlier(1)).isFalse();
    }

    /** The scored gameweeks that match, as "first-last"; null for none. */
    private static String rounds(IntPredicate matching) {
        int[] rounds = IntStream.rangeClosed(1, LATEST).filter(matching).toArray();
        return rounds.length == 0 ? null : rounds[0] + "-" + rounds[rounds.length - 1];
    }

    private static List<RoundSpan> sprints(String... codes) {
        return List.of(codes).stream().map(CompetitionPhaseFixtures::s).toList();
    }
}
