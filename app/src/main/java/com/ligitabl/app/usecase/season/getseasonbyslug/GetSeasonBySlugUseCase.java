package com.ligitabl.app.usecase.season.getseasonbyslug;

import org.springframework.stereotype.Service;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.UseCase;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.shared.validation.RequestValidator;
import com.ligitabl.app.usecase.season.shared.SeasonDto;
import com.ligitabl.app.usecase.shared.HierarchyValidator;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class GetSeasonBySlugUseCase implements UseCase<GetSeasonBySlugQuery, Either<UseCaseError, SeasonDto>> {

    private final HierarchyValidator hierarchyValidator;
    private final RequestValidator requestValidator;

    @Override
    public Either<UseCaseError, SeasonDto> execute(GetSeasonBySlugQuery query) {
        return requestValidator
                .validate(query)
                .flatMap(q -> hierarchyValidator.validateCompetitionAndSeason(q.competitionSlug(), q.seasonSlug()))
                .map(SeasonDto::from);
    }
}
