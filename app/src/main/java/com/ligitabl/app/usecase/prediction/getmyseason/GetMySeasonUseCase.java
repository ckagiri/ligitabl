package com.ligitabl.app.usecase.prediction.getmyseason;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.shared.errors.UseCaseErrors;
import com.ligitabl.model.domain.league.Competition;
import com.ligitabl.model.domain.league.PhaseRules;
import com.ligitabl.model.domain.league.RoundSpan;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.Team;
import com.ligitabl.model.domain.prediction.HitDistribution;
import com.ligitabl.model.domain.prediction.ResultTeamRank;
import com.ligitabl.model.query.GameweekResult;
import com.ligitabl.model.repo.CompetitionRepo;
import com.ligitabl.model.repo.LeaderboardRepo;
import com.ligitabl.model.repo.RoundResultRepo;
import com.ligitabl.model.repo.SeasonRepo;
import com.ligitabl.model.repo.TeamRepo;

import lombok.RequiredArgsConstructor;

/** How a player's active season is going: points, closeness and which teams they misjudge. */
@Service
@RequiredArgsConstructor
public class GetMySeasonUseCase {

    private final SeasonRepo seasonRepo;
    private final CompetitionRepo competitionRepo;
    private final RoundResultRepo roundResultRepo;
    private final LeaderboardRepo leaderboardRepo;
    private final TeamRepo teamRepo;
    private final CompetitionDefaults competitionDefaults;

    public Either<UseCaseError, MySeason> execute(GetMySeasonQuery query) {
        return Either.<UseCaseError, Season>ofOptional(
                        seasonRepo.findActiveSeason(competitionDefaults.defaultCompetitionSlug()),
                        () -> UseCaseErrors.notFound("No active season available"))
                .map(season -> build(season, settledResults(query.userId(), season), query));
    }

    /** Leaves out a round that is finalized but not advanced: My Table still shows it as being scored. */
    private List<GameweekResult> settledResults(UUID userId, Season season) {
        Integer lastAdvanced = leaderboardRepo.resolveEffectiveToRound(season.getId(), 1, season.getMaxRounds());
        return lastAdvanced == null
                ? List.of()
                : roundResultRepo.findGameweekResults(userId, season.getId(), lastAdvanced);
    }

    private MySeason build(Season season, List<GameweekResult> results, GetMySeasonQuery query) {
        if (results.isEmpty()) {
            return MySeason.empty(season.getMaxHitPoints());
        }
        SeasonRange range = SeasonRange.of(scoredSprints(results), query.from(), query.to());
        List<GameweekResult> comparedResults =
                results.stream().filter(r -> range.compares(r.round())).toList();
        List<Gameweek> compared = gameweeks(results).stream()
                .filter(gameweek -> range.compares(gameweek.round()))
                .toList();
        List<Gameweek> shown = compared.stream()
                .filter(gameweek -> range.shows(gameweek.round()))
                .toList();
        int earlier = (int) compared.stream()
                .filter(gameweek -> range.isEarlier(gameweek.round()))
                .count();
        GameweekSplit split = new GameweekSplit(earlier, compared.size() - earlier);
        return new MySeason(
                season.getMaxHitPoints(),
                range,
                shown,
                compared,
                split,
                bands(compared, split),
                teams(comparedResults, split, shown.size()));
    }

    private List<RoundSpan> scoredSprints(List<GameweekResult> results) {
        List<RoundSpan> phases = competitionRepo
                .findBySlug(competitionDefaults.defaultCompetitionSlug())
                .map(Competition::getPhases)
                .orElse(null);
        if (phases == null) {
            return List.of();
        }
        return PhaseRules.sprintsOf(phases).stream()
                .filter(sprint ->
                        results.stream().anyMatch(r -> sprint.getFrom() <= r.round() && r.round() <= sprint.getTo()))
                .sorted(Comparator.comparingInt(RoundSpan::getFrom))
                .toList();
    }

    /** Works out changes over every scored gameweek, so the first one in a range still has its own. */
    private static List<Gameweek> gameweeks(List<GameweekResult> results) {
        List<Gameweek> gameweeks = new ArrayList<>();
        Gameweek previous = null;
        for (GameweekResult r : results) {
            int score = r.result().getTotalScore();
            boolean follows = previous != null && previous.round() == r.round() - 1;
            previous = new Gameweek(
                    r.round(),
                    score,
                    follows ? score - previous.score() : null,
                    r.result().hitDistribution(),
                    r.result().pointsLostByBand());
            gameweeks.add(previous);
        }
        return gameweeks;
    }

    private static Bands bands(List<Gameweek> gameweeks, GameweekSplit split) {
        return new Bands(
                band(gameweeks, split, HitDistribution::perfect),
                band(gameweeks, split, HitDistribution::closeCalls),
                band(gameweeks, split, HitDistribution::nearMisses),
                band(gameweeks, split, HitDistribution::bigMisses));
    }

    private static Trend band(List<Gameweek> gameweeks, GameweekSplit split, ToIntFunction<HitDistribution> count) {
        return split.trend(gameweeks.stream()
                .map(gameweek -> count.applyAsInt(gameweek.picks()))
                .toList());
    }

    private List<TeamMisses> teams(List<GameweekResult> results, GameweekSplit split, int shown) {
        Map<String, List<Integer>> missesByCode = results.stream()
                .flatMap(r -> r.result().getRankings().stream())
                .collect(Collectors.groupingBy(
                        rank -> rank.getRanking().getCode(),
                        LinkedHashMap::new,
                        Collectors.mapping(ResultTeamRank::getHit, Collectors.toList())));
        Map<String, String> names = teamRepo.findAllByCodes(missesByCode.keySet()).stream()
                .collect(Collectors.toMap(Team::getCode, GetMySeasonUseCase::compactName));

        return missesByCode.entrySet().stream()
                // A team without a miss for every gameweek has nothing to line up against the split.
                .filter(entry -> entry.getValue().size() == results.size())
                .map(entry -> TeamMisses.of(
                        names.getOrDefault(entry.getKey(), entry.getKey()), split.trend(entry.getValue()), shown))
                .sorted(TeamMisses.BEST_FIRST.reversed())
                .toList();
    }

    private static String compactName(Team team) {
        if (team.getShorterName() != null) {
            return team.getShorterName();
        }
        return team.getShortName() != null ? team.getShortName() : team.getCode();
    }
}
