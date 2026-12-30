package com.ligitabl.app.ui.testdata;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.testsupport.TestCalendar;
import com.ligitabl.model.domain.contest.Contest;
import com.ligitabl.model.domain.league.CompetitionPhaseFixtures;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.SeasonSlug;
import com.ligitabl.model.domain.league.SeasonState;
import com.ligitabl.model.domain.league.Standings;
import com.ligitabl.model.domain.league.StandingsMetadata;
import com.ligitabl.model.domain.league.StandingsTeamRank;
import com.ligitabl.model.domain.league.Team;
import com.ligitabl.model.repo.ContestRepo;
import com.ligitabl.model.repo.SeasonRepo;
import com.ligitabl.model.repo.StandingsRepo;

import lombok.RequiredArgsConstructor;
import lombok.Setter;

/**
 * A whole season, in play unless told otherwise: the default competition pointing at it,
 * {@link Teams}, the main contest, every earlier round advanced, the current round as given and the
 * one after it open. {@code build()} checks that the season is in the phase that was asked for.
 */
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@RequiredArgsConstructor
@Setter
public class SeasonBuilder {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final CompetitionDefaults competitionDefaults;
    private final SeasonRepo seasonRepo;
    private final ContestRepo contestRepo;
    private final StandingsRepo standingsRepo;
    private final Teams teams;
    private final ObjectProvider<RoundBuilder> roundBuilders;
    private final Clock clock;

    private String name = TestCalendar.SEASON_NAME;
    private String slug = TestCalendar.SEASON_SLUG;
    private int maxRounds = 38;
    private RoundBuilder currentRound;
    private LocalDate startDate = TestCalendar.SEASON_START;
    private LocalDate endDate = TestCalendar.SEASON_END;
    private boolean completed;
    private OffsetDateTime preSeasonOpensAt;
    private OffsetDateTime predictionsOpenAt;

    private SeasonState phase = SeasonState.IN_PLAY;
    private boolean setupMode;
    private final Map<Integer, List<String>> standings = new HashMap<>();

    /** An open current round at {@code position}. */
    public SeasonBuilder withCurrentRound(int position) {
        return withCurrentRound(roundBuilders.getObject().setPosition(position));
    }

    public SeasonBuilder withCurrentRound(RoundBuilder round) {
        return setCurrentRound(round);
    }

    /** The current round is the season's last. */
    public SeasonBuilder onLastRound(RoundBuilder round) {
        return withCurrentRound(round).setMaxRounds(round.position());
    }

    /** Registration is open; predictions open {@code fromNow}. */
    public SeasonBuilder preSeason(Duration predictionsOpenIn) {
        return setPhase(SeasonState.PRE_SEASON)
                .setPreSeasonOpensAt(now().minusDays(1))
                .setPredictionsOpenAt(now().plus(predictionsOpenIn))
                .setStartDate(now().plus(predictionsOpenIn).toLocalDate().plusDays(1))
                .withCurrentRound(roundBuilders
                        .getObject()
                        .withFirstKickOffIn(predictionsOpenIn.plus(RoundBuilder.OPEN_KICKOFF_IN)));
    }

    /** Played to the end and closed by an admin, with no date for the next pre-season. */
    public SeasonBuilder offSeason() {
        LocalDate yesterday = now().toLocalDate().minusDays(1);
        return setPhase(SeasonState.OFF_SEASON)
                .setCompleted(true)
                .setEndDate(yesterday)
                .setStartDate(yesterday.minusMonths(10))
                .onLastRound(roundBuilders.getObject().setPosition(5).advanced());
    }

    public SeasonBuilder withPreSeasonOpeningIn(Duration fromNow) {
        return setPreSeasonOpensAt(now().plus(fromNow));
    }

    /** Closed, with pre-season open but no new season to take over. */
    public SeasonBuilder inactive() {
        return setPhase(SeasonState.INACTIVE).setCompleted(true).setPreSeasonOpensAt(now().minusDays(1));
    }

    /** An admin has detached the main contest to change the fixtures. */
    public SeasonBuilder inSetupMode() {
        return setSetupMode(true);
    }

    /** The league table after {@code round}, by position only. Rounds without one have no standings. */
    public SeasonBuilder withStandings(int round, String... codesInOrder) {
        standings.put(round, List.of(codesInOrder));
        return this;
    }

    public Season build() {
        if (currentRound == null) {
            withCurrentRound(5);
        }
        UUID seasonId = UUID.randomUUID();
        UUID competitionId = insertCompetition(seasonId);
        insertSeasonRow(seasonId, competitionId);

        List<Team> createdTeams = teams.createAll();
        for (int position = 1; position < currentRound.position(); position++) {
            roundBuilders.getObject().setPosition(position).advanced().buildIn(seasonId, createdTeams);
        }
        Round current = currentRound.buildIn(seasonId, createdTeams);
        if (current.getPosition() < maxRounds) {
            roundBuilders
                    .getObject()
                    .setPosition(current.getPosition() + 1)
                    .withFirstKickOffIn(RoundBuilder.OPEN_KICKOFF_IN.plusDays(7))
                    .buildIn(seasonId, createdTeams);
        }
        standings.forEach((round, codes) -> standingsRepo.create(Standings.builder()
                .seasonId(seasonId)
                .roundPosition(round)
                .rankings(unplayed(codes))
                .finalised(true)
                .finalisedAt(now())
                .build()));
        Contest mainContest = contestRepo.save(Contest.builder()
                .seasonId(seasonId)
                .name("Main League")
                .fromRoundPosition(1)
                .toRoundPosition(maxRounds)
                .build());

        Season season = seasonRepo.save(seasonRepo.findById(seasonId).orElseThrow().toBuilder()
                .maxHitPoints(Teams.maxHitPoints())
                .initialRankings(Teams.baseline())
                .mainContestId(mainContest.getId())
                .currentRoundId(current.getId())
                .currentMatchDay(current.getPosition())
                .completed(completed)
                .preSeasonOpensAt(preSeasonOpensAt)
                .predictionsOpenAt(predictionsOpenAt)
                .build());
        if (setupMode) {
            season.enterSetupMode();
            season = seasonRepo.save(season);
        }

        SeasonState state = season.getSeasonState(clock.instant());
        if (state != phase) {
            throw new IllegalStateException("Asked for " + phase + " but built " + state + " at " + clock.instant());
        }
        return season;
    }

    private static List<StandingsTeamRank> unplayed(List<String> codes) {
        return Teams.ranked(codes).stream()
                .map(rank -> StandingsTeamRank.builder()
                        .ranking(rank)
                        .metadata(StandingsMetadata.builder().build())
                        .build())
                .toList();
    }

    private OffsetDateTime now() {
        return clock.instant().atOffset(ZoneOffset.UTC);
    }

    private UUID insertCompetition(UUID activeSeasonId) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO t_competition (pk_id, c_name, c_slug, c_code, c_phases, fk_active_season_id)"
                        + " VALUES (?,?,?,?,?::jsonb,?)",
                id,
                "Premier League",
                competitionDefaults.defaultCompetitionSlug(),
                "PL",
                phasesJson(),
                activeSeasonId);
        return id;
    }

    /** {@code SeasonRepo.save} only updates, so the row has to exist first. */
    private void insertSeasonRow(UUID id, UUID competitionId) {
        jdbc.update(
                "INSERT INTO t_season (pk_id, c_client_id, fk_competition_id, c_name, c_slug, c_start_date,"
                        + " c_end_date, c_max_rounds, c_total_teams, c_initial_rankings, c_current_match_day)"
                        + " VALUES (?,?,?,?,?,?,?,?,?,'[]'::jsonb,1)",
                id,
                Seq.next(),
                competitionId,
                name,
                SeasonSlug.of(slug).value(),
                startDate,
                endDate,
                maxRounds,
                Teams.baseline().size());
    }

    private String phasesJson() {
        try {
            return objectMapper.writeValueAsString(CompetitionPhaseFixtures.phases());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
