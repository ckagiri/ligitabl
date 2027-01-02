package com.ligitabl.app.web.predictions.myseason;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.ui.ExtendedModelMap;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ligitabl.app.auth.security.WebUserDetails;
import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.errors.UseCaseErrors;
import com.ligitabl.app.usecase.prediction.getmyseason.Bands;
import com.ligitabl.app.usecase.prediction.getmyseason.Gameweek;
import com.ligitabl.app.usecase.prediction.getmyseason.GameweekSplit;
import com.ligitabl.app.usecase.prediction.getmyseason.GetMySeasonQuery;
import com.ligitabl.app.usecase.prediction.getmyseason.GetMySeasonUseCase;
import com.ligitabl.app.usecase.prediction.getmyseason.MySeason;
import com.ligitabl.app.usecase.prediction.getmyseason.SeasonRange;
import com.ligitabl.app.usecase.prediction.getmyseason.Trend;
import com.ligitabl.model.domain.league.CompetitionPhaseFixtures;
import com.ligitabl.model.domain.league.RoundSpan;
import com.ligitabl.model.domain.prediction.HitDistribution;

class MySeasonControllerTest {

    private static final UUID USER_ID = UUID.randomUUID();

    private final GetMySeasonUseCase useCase = mock(GetMySeasonUseCase.class);
    private final MySeasonController controller = new MySeasonController(useCase, new ObjectMapper());
    private final ExtendedModelMap model = new ExtendedModelMap();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void sendsGuestsToMyTable() {
        assertThat(controller.page(null, null, null, model, response)).isEqualTo("redirect:/my-table");
        verifyNoInteractions(useCase);
    }

    @Test
    void namesTheGameweeksInEachAverage_andDrawsOnlyTheRange() {
        givenSeason(season(4, 15, 11));

        assertThat(openPage()).isEqualTo("my-season");
        assertThat(model.get("earlierLabel")).isEqualTo("GW4–10");
        assertThat(model.get("recentLabel")).isEqualTo("GW11–15");
        assertThat(model.get("pointsJson").toString())
                .contains("\"round\":11", "\"grade\":\"C\"")
                .doesNotContain("\"round\":10,");
    }

    @Test
    void namesTheSprintsInThePointsKey() {
        givenSeason(season(1, 18, 15, sprints("S1", "S2", "S3", "S4")));

        openPage();

        assertThat(model.get("earlierSprints")).isEqualTo("S1–S3");
        assertThat(model.get("recentSprints")).isEqualTo("S4");
    }

    @Test
    void namesOneSprint_whereTwoOverlap() {
        givenSeason(season(
                10,
                14,
                12,
                List.of(CompetitionPhaseFixtures.sprint("S4", 10, 12), CompetitionPhaseFixtures.sprint("S5", 12, 14))));

        openPage();

        assertThat(model.get("earlierSprints")).isEqualTo("S4");
        assertThat(model.get("recentSprints")).isEqualTo("S5");
    }

    @Test
    void namesTheGameweeksInThePointsKey_whileThereIsOneSprint() {
        givenSeason(season(1, 3, 1, sprints("S1")));

        openPage();

        assertThat(model.get("recentSprints")).isEqualTo("GW1–3");
    }

    @Test
    void hasOneAverageEarlyOn() {
        givenSeason(season(1, 1, 1));

        openPage();

        assertThat(model.get("earlierLabel")).isNull();
        assertThat(model.get("recentLabel")).isEqualTo("GW1");
    }

    @Test
    void drawsNothingBeforeTheFirstResult() {
        givenSeason(new MySeason(
                200,
                new SeasonRange(List.of(), null, null),
                List.of(),
                List.of(),
                new GameweekSplit(0, 0, 0),
                null,
                null,
                List.of()));

        assertThat(openPage()).isEqualTo("my-season");
        assertThat(model.get("chart")).isNull();
    }

    @Test
    void showsTheErrorPageWithoutASeason() {
        when(useCase.execute(new GetMySeasonQuery(USER_ID, 5, 9)))
                .thenReturn(Either.left(UseCaseErrors.notFound("No active season available")));

        assertThat(openPage()).isEqualTo("error");
        assertThat(response.getStatus()).isEqualTo(404);
    }

    private String openPage() {
        var user = new WebUserDetails(USER_ID, "T2ADsSc8hQ", "player@test.com", "Player", null, Set.of());
        var authentication = new UsernamePasswordAuthenticationToken(user, null, Set.of());
        SecurityContextHolder.getContext().setAuthentication(authentication);
        return controller.page(5, 9, authentication, model, response);
    }

    private void givenSeason(MySeason season) {
        when(useCase.execute(new GetMySeasonQuery(USER_ID, 5, 9))).thenReturn(Either.right(season));
    }

    private static List<RoundSpan> sprints(String... codes) {
        return Stream.of(codes).map(CompetitionPhaseFixtures::s).toList();
    }

    private static MySeason season(int firstRound, int lastRound, int shownFrom) {
        return season(firstRound, lastRound, shownFrom, List.of());
    }

    private static MySeason season(int firstRound, int lastRound, int shownFrom, List<RoundSpan> sprints) {
        List<Gameweek> compared = IntStream.rangeClosed(firstRound, lastRound)
                .mapToObj(round ->
                        new Gameweek(round, 150, new HitDistribution(5, 4, 5, 6), new HitDistribution(0, 4, 12, 34)))
                .toList();
        List<Gameweek> shown = compared.stream()
                .filter(gameweek -> gameweek.round() >= shownFrom)
                .toList();
        Trend trend = new Trend(shown.stream().map(Gameweek::round).toList(), null, BigDecimal.ONE);
        return new MySeason(
                200,
                new SeasonRange(sprints, null, null),
                shown,
                compared,
                new GameweekSplit(shownFrom - firstRound, shown.size(), shown.size()),
                new Trend(shown.stream().map(Gameweek::score).toList(), null, BigDecimal.valueOf(150)),
                new Bands(trend, trend, trend, trend),
                List.of());
    }
}
