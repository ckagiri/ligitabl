package com.ligitabl.app.usecase.season.getseasons;

import java.util.List;

import org.springframework.stereotype.Service;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.UseCase;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.shared.validation.RequestValidator;
import com.ligitabl.app.usecase.season.shared.SeasonDto;
import com.ligitabl.app.usecase.shared.HierarchyValidator;
import com.ligitabl.model.domain.league.Competition;
import com.ligitabl.model.repo.SeasonRepo;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class GetSeasonsUseCase implements UseCase<GetSeasonsQuery, Either<UseCaseError, List<SeasonDto>>> {

    private final HierarchyValidator hierarchyValidator;
    private final SeasonRepo seasonRepo;
    private final RequestValidator requestValidator;

    @Override
    public Either<UseCaseError, List<SeasonDto>> execute(GetSeasonsQuery query) {
        return requestValidator
                .validate(query)
                .flatMap(q -> hierarchyValidator.validateCompetition(q.competitionSlug()))
                .map(Competition::getId)
                .map(seasonRepo::findAllByCompetitionId)
                .map(SeasonDto::listOf);
    }
}
