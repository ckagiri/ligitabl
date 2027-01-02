package com.ligitabl.app.usecase.prediction.getmyseason;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.model.domain.league.Competition;
import com.ligitabl.model.domain.league.CompetitionPhaseFixtures;
import com.ligitabl.model.domain.league.RoundSpan;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.Team;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.HitDistribution;
import com.ligitabl.model.domain.prediction.ResultTeamRank;
import com.ligitabl.model.domain.prediction.RoundResult;
import com.ligitabl.model.query.GameweekResult;
import com.ligitabl.model.repo.CompetitionRepo;
import com.ligitabl.model.repo.LeaderboardRepo;
import com.ligitabl.model.repo.RoundResultRepo;
import com.ligitabl.model.repo.SeasonRepo;
import com.ligitabl.model.repo.TeamRepo;

class GetMySeasonUseCaseTest {

    private static final String SLUG = "premier-league";
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID SEASON_ID = UUID.randomUUID();

    private final SeasonRepo seasonRepo = mock(SeasonRepo.class);
    private final CompetitionRepo competitionRepo = mock(CompetitionRepo.class);
    private final RoundResultRepo roundResultRepo = mock(RoundResultRepo.class);
    private final LeaderboardRepo leaderboardRepo = mock(LeaderboardRepo.class);
    private final TeamRepo teamRepo = mock(TeamRepo.class);
    private final GetMySeasonUseCase useCase = new GetMySeasonUseCase(
            seasonRepo, competitionRepo, roundResultRepo, leaderboardRepo, teamRepo, new CompetitionDefaults(SLUG));

    @BeforeEach
    void setup() {
        lenient()
                .when(seasonRepo.findActiveSeason(SLUG))
                .thenReturn(Optional.of(Season.builder()
                        .id(SEASON_ID)
                        .maxRounds(38)
                        .maxHitPoints(200)
                        .build()));
        lenient()
                .when(competitionRepo.findBySlug(SLUG))
                .thenReturn(Optional.of(Competition.builder()
                        .phases(CompetitionPhaseFixtures.phases())
                        .build()));
    }

    @Test
    void noActiveSeasonIsAnError() {
        when(seasonRepo.findActiveSeason(SLUG)).thenReturn(Optional.empty());

        assertThat(useCase.execute(new GetMySeasonQuery(USER_ID, null, null)).isLeft())
                .isTrue();
    }

    @Test
    void isEmptyUntilARoundHasAdvanced() {
        when(leaderboardRepo.resolveEffectiveToRound(SEASON_ID, 1, 38)).thenReturn(null);

        assertThat(mySeason().isEmpty()).isTrue();
        verifyNoInteractions(roundResultRepo);
    }

    @Test
    void isEmptyForAPlayerWithNoResults() {
        givenResults(List.of());

        assertThat(mySeason().isEmpty()).isTrue();
    }

    @Test
    void countsEachBandPerGameweek() {
        givenResults(List.of(result(3, 190, 0, 1, 2, 4), result(4, 180, 0, 0, 3, 9)));

        MySeason season = mySeason();

        assertThat(season.gameweeks())
                .containsExactly(
                        new Gameweek(3, 190, null, new HitDistribution(1, 1, 1, 1), new HitDistribution(0, 1, 2, 4)),
                        new Gameweek(4, 180, -10, new HitDistribution(2, 0, 1, 1), new HitDistribution(0, 0, 3, 9)));
        assertThat(season.bands().perfect().values()).containsExactly(1, 2);
        assertThat(season.bands().bigMisses().recent()).isEqualByComparingTo("1.0");
        assertThat(season.bands().highest()).isEqualTo(2);
    }

    @Test
    void hasNoChange_afterAMissedGameweek() {
        givenResults(List.of(result(1, 190, 0), result(3, 180, 0)));

        assertThat(mySeason().gameweeks()).extracting(Gameweek::change).containsOnlyNulls();
    }

    @Test
    void ordersTeamsByPointsLost() {
        givenResults(IntStream.rangeClosed(1, 6)
                .mapToObj(round -> result(round, 180, 0, 4, 3, 3))
                .toList());

        MySeason season = mySeason();

        assertThat(season.teams()).extracting(TeamMisses::teamName).containsExactly("T1", "T3", "T2", "T0");
        assertThat(season.costliestTeams()).extracting(TeamMisses::pointsLost).containsExactly(24, 18);
        assertThat(season.bestKnownTeams()).extracting(TeamMisses::teamName).containsExactly("T0", "T2");
        assertThat(season.bestKnownTeams().getFirst().perfects()).isEqualTo(6);
    }

    /** T0 costs more over the season, T1 more in S3. */
    @Test
    void ranksTeamsOnTheSprintShown_besideTheSprintBeforeIt() {
        givenResults(IntStream.rangeClosed(1, 11)
                .mapToObj(round -> round <= 4
                        ? result(round, 180, 9, 9)
                        : round <= 9 ? result(round, 180, 9, 2) : result(round, 190, 1, 5))
                .toList());

        assertThat(mySeason().teams().getFirst().teamName()).isEqualTo("T0");

        MySeason sprint = mySeason(10, 14);

        TeamMisses costliest = sprint.teams().getFirst();
        assertThat(costliest.teamName()).isEqualTo("T1");
        assertThat(costliest.pointsLost()).isEqualTo(10);
        assertThat(costliest.perfects()).isZero();
        assertThat(costliest.misses().values()).containsExactly(5, 5);
        assertThat(costliest.misses().earlier()).isEqualByComparingTo("2");
        assertThat(costliest.misses().recent()).isEqualByComparingTo("5");
        assertThat(sprint.split()).isEqualTo(new GameweekSplit(5, 2, 2));
        assertThat(sprint.gameweeks()).extracting(Gameweek::round).containsExactly(10, 11);
        assertThat(sprint.biggestMiss()).isEqualTo(5);
        assertThat(sprint.gameweeks().getFirst().change()).isEqualTo(10);
    }

    @Test
    void offersOnlySprintsWithAScoredGameweek() {
        givenResults(List.of(result(7, 180, 0), result(10, 180, 0)));

        assertThat(mySeason().range().sprints()).extracting(RoundSpan::getCode).containsExactly("S2", "S3");
    }

    @Test
    void showsTheSeasonAsOneAverage_whenNoSprintsAreConfigured() {
        when(competitionRepo.findBySlug(SLUG))
                .thenReturn(Optional.of(Competition.builder().build()));
        givenResults(List.of(result(1, 180, 0), result(5, 180, 0)));

        MySeason season = mySeason(1, 4);

        assertThat(season.gameweeks()).hasSize(2);
        assertThat(season.split()).isEqualTo(new GameweekSplit(0, 2, 2));
    }

    @Test
    void usesTheCompactTeamName_orTheCodeWithoutATeam() {
        when(teamRepo.findAllByCodes(any()))
                .thenReturn(List.of(Team.builder()
                        .tla("T0")
                        .shortName("Manchester United")
                        .shorterName("Man Utd")
                        .build()));
        givenResults(List.of(result(1, 190, 0, 1)));

        assertThat(mySeason().teams()).extracting(TeamMisses::teamName).containsExactlyInAnyOrder("Man Utd", "T1");
    }

    private MySeason mySeason() {
        return mySeason(null, null);
    }

    private MySeason mySeason(Integer from, Integer to) {
        return useCase.execute(new GetMySeasonQuery(USER_ID, from, to)).get();
    }

    private void givenResults(List<GameweekResult> results) {
        when(leaderboardRepo.resolveEffectiveToRound(SEASON_ID, 1, 38)).thenReturn(18);
        when(roundResultRepo.findGameweekResults(USER_ID, SEASON_ID, 18)).thenReturn(results);
    }

    /** Misses for teams T0, T1 and so on. */
    private static GameweekResult result(int round, int score, int... misses) {
        List<ResultTeamRank> ranks = new ArrayList<>();
        for (int i = 0; i < misses.length; i++) {
            ranks.add(new ResultTeamRank(TeamRank.of("T" + i, i + 1), i + 1 + misses[i], misses[i]));
        }
        return new GameweekResult(
                round, RoundResult.builder().rankings(ranks).totalScore(score).build());
    }
}
