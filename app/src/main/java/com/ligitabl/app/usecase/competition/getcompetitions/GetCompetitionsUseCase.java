package com.ligitabl.app.usecase.competition.getcompetitions;

import java.util.List;

import org.springframework.stereotype.Service;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.UseCase;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.usecase.competition.shared.CompetitionDto;
import com.ligitabl.model.repo.CompetitionRepo;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class GetCompetitionsUseCase implements UseCase<Void, Either<UseCaseError, List<CompetitionDto>>> {

    private final CompetitionRepo competitionRepo;

    @Override
    public Either<UseCaseError, List<CompetitionDto>> execute(Void unused) {
        return Either.right(CompetitionDto.listOf(competitionRepo.findAll()));
    }
}
