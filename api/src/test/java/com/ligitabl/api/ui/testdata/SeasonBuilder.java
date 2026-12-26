package com.ligitabl.api.ui.testdata;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ligitabl.api.config.CompetitionDefaults;
import com.ligitabl.api.testsupport.TestCalendar;
import com.ligitabl.model.domain.contest.Contest;
import com.ligitabl.model.domain.league.CompetitionPhaseFixtures;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.SeasonSlug;
import com.ligitabl.model.domain.league.SeasonState;
import com.ligitabl.model.domain.league.Team;
import com.ligitabl.model.repo.ContestRepo;
import com.ligitabl.model.repo.SeasonRepo;

import lombok.RequiredArgsConstructor;
import lombok.Setter;

/**
 * A whole in-play season: the default competition pointing at it, {@link Teams}, the main contest,
 * every earlier round advanced, the current round as given and the one after it open.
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
    private final Teams teams;
    private final ObjectProvider<RoundBuilder> roundBuilders;
    private final Clock clock;

    private String name = TestCalendar.SEASON_NAME;
    private String slug = TestCalendar.SEASON_SLUG;
    private int maxRounds = 38;
    private RoundBuilder currentRound;

    /** An open current round at {@code position}. */
    public SeasonBuilder withCurrentRound(int position) {
        return withCurrentRound(roundBuilders.getObject().setPosition(position));
    }

    public SeasonBuilder withCurrentRound(RoundBuilder round) {
        return setCurrentRound(round);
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
        Contest mainContest = contestRepo.save(Contest.builder()
                .seasonId(seasonId)
                .name("Main League")
                .fromRoundPosition(1)
                .toRoundPosition(maxRounds)
                .build());

        Season season = seasonRepo.save(seasonRepo.findById(seasonId).orElseThrow().toBuilder()
                .maxHitPoints(Teams.baseline().size() * Teams.baseline().size() / 2)
                .initialRankings(Teams.baseline())
                .mainContestId(mainContest.getId())
                .currentRoundId(current.getId())
                .currentMatchDay(current.getPosition())
                .build());

        SeasonState state = season.getSeasonState(clock.instant());
        if (state != SeasonState.IN_PLAY) {
            throw new IllegalStateException("Built a season that is " + state + " at " + clock.instant());
        }
        return season;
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
                TestCalendar.SEASON_START,
                TestCalendar.SEASON_END,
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
