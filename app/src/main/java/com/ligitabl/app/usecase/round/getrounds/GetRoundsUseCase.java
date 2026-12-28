package com.ligitabl.app.usecase.round.getrounds;

import java.util.List;

import org.springframework.stereotype.Service;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.UseCase;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.shared.validation.RequestValidator;
import com.ligitabl.app.usecase.round.shared.RoundDto;
import com.ligitabl.app.usecase.shared.HierarchyValidator;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.repo.RoundRepo;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class GetRoundsUseCase implements UseCase<GetRoundsQuery, Either<UseCaseError, List<RoundDto>>> {

    private final HierarchyValidator hierarchyValidator;
    private final RoundRepo roundRepo;
    private final RequestValidator requestValidator;

    @Override
    public Either<UseCaseError, List<RoundDto>> execute(GetRoundsQuery query) {
        return requestValidator
                .validate(query)
                .flatMap(q -> hierarchyValidator.validateCompetitionAndSeason(q.competitionSlug(), q.seasonSlug()))
                .map(Season::getId)
                .map(roundRepo::findBySeasonId)
                .map(RoundDto::listOf);
    }
}
