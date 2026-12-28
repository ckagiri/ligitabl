package com.ligitabl.app.usecase.match.getroundmatches;

import java.util.List;

import org.springframework.stereotype.Service;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.UseCase;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.shared.validation.RequestValidator;
import com.ligitabl.app.usecase.match.shared.MatchDto;
import com.ligitabl.app.usecase.match.shared.MatchEnricher;
import com.ligitabl.app.usecase.shared.HierarchyValidator;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.repo.MatchRepo;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class GetRoundMatchesUseCase implements UseCase<GetRoundMatchesQuery, Either<UseCaseError, List<MatchDto>>> {

    private final HierarchyValidator hierarchyValidator;
    private final MatchRepo matchRepo;
    private final MatchEnricher matchEnricher;
    private final RequestValidator requestValidator;

    @Override
    public Either<UseCaseError, List<MatchDto>> execute(GetRoundMatchesQuery query) {
        return requestValidator
                .validate(query)
                .flatMap(q -> hierarchyValidator.validateCompetitionSeasonAndRound(
                        q.competitionSlug(), q.seasonSlug(), q.position()))
                .map(Round::getId)
                .map(matchRepo::findByRoundId)
                .flatMap(matchEnricher::enrichWithTeams);
    }
}
