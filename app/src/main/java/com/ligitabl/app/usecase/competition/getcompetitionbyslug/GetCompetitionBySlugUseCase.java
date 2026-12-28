package com.ligitabl.app.usecase.competition.getcompetitionbyslug;

import org.springframework.stereotype.Service;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.UseCase;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.shared.validation.RequestValidator;
import com.ligitabl.app.usecase.competition.shared.CompetitionDto;
import com.ligitabl.app.usecase.shared.HierarchyValidator;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class GetCompetitionBySlugUseCase
        implements UseCase<GetCompetitionBySlugQuery, Either<UseCaseError, CompetitionDto>> {

    private final HierarchyValidator hierarchyValidator;
    private final RequestValidator requestValidator;

    @Override
    public Either<UseCaseError, CompetitionDto> execute(GetCompetitionBySlugQuery query) {
        return requestValidator
                .validate(query)
                .flatMap(q -> hierarchyValidator.validateCompetition(q.slug()))
                .map(CompetitionDto::from);
    }
}
