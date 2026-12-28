package com.ligitabl.app.usecase.matchadmin.getmatchadmindetails;

import static com.ligitabl.app.shared.ValidationUtils.requireFound;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.UseCase;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.shared.errors.UseCaseErrors;
import com.ligitabl.app.usecase.shared.HierarchyValidator;
import com.ligitabl.app.usecase.shared.HierarchyValidator.HierarchyContext;
import com.ligitabl.model.domain.league.Match;
import com.ligitabl.model.domain.league.MatchStatus;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.repo.MatchRepo;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class GetMatchAdminDetailsUseCase
        implements UseCase<GetMatchAdminDetailsQuery, Either<UseCaseError, MatchAdminDetailsDto>> {

    private final MatchRepo matchRepo;
    private final HierarchyValidator hierarchyValidator;
    private final CompetitionDefaults competitionDefaults;

    @Override
    public Either<UseCaseError, MatchAdminDetailsDto> execute(GetMatchAdminDetailsQuery query) {
        return resolveHierarchy(query)
                .flatMap(ctx -> findMatch(ctx.round(), query.matchSlug())
                        .map(match -> new Context(ctx.season(), ctx.round(), match)))
                .map(ctx -> MatchAdminDetailsDto.builder()
                        .matchId(ctx.match().getId())
                        .matchSlug(ctx.match().getSlug())
                        .status(ctx.match().getStatus())
                        .roundPosition(ctx.round().getPosition())
                        .availableActions(actionsFor(ctx.season(), ctx.match()))
                        .build());
    }

    private Either<UseCaseError, HierarchyContext> resolveHierarchy(GetMatchAdminDetailsQuery query) {
        String competitionIdentifier = query.competitionIdentifier() == null
                        || query.competitionIdentifier().isBlank()
                ? competitionDefaults.defaultCompetitionSlug()
                : query.competitionIdentifier();

        return hierarchyValidator.resolveHierarchy(competitionIdentifier, query.roundPosition());
    }

    private Either<UseCaseError, Match> findMatch(Round round, String matchSlug) {
        return requireFound(
                matchRepo.findByRoundIdAndSlug(round.getId(), matchSlug),
                UseCaseErrors.notFound("Match", "slug", matchSlug));
    }

    private static List<String> actionsFor(Season season, Match match) {
        boolean setup = season.isInSetupMode();
        MatchStatus status = match.getStatus();

        List<String> actions = new ArrayList<>(Match.validTransitionsFrom(status, setup).stream()
                .map(target -> "TRANSITION_TO_" + target.name())
                .toList());

        boolean reschedulable = setup
                || (status != MatchStatus.SUSPENDED && status != MatchStatus.LIVE && status != MatchStatus.FINISHED);
        if (reschedulable) {
            actions.add("RESCHEDULE");
        }

        return actions;
    }

    private record Context(Season season, Round round, Match match) {}
}
