package com.ligitabl.app.usecase.round.getroundbyposition;

import org.springframework.stereotype.Service;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.UseCase;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.shared.validation.RequestValidator;
import com.ligitabl.app.usecase.round.shared.RoundDto;
import com.ligitabl.app.usecase.shared.HierarchyValidator;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class GetRoundByPositionUseCase implements UseCase<GetRoundByPositionQuery, Either<UseCaseError, RoundDto>> {

    private final HierarchyValidator hierarchyValidator;
    private final RequestValidator requestValidator;

    @Override
    public Either<UseCaseError, RoundDto> execute(GetRoundByPositionQuery query) {
        return requestValidator
                .validate(query)
                .flatMap(q -> hierarchyValidator.validateCompetitionSeasonAndRound(
                        q.competitionSlug(), q.seasonSlug(), q.position()))
                .map(RoundDto::from);
    }
}
