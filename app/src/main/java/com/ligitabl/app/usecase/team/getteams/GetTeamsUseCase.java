package com.ligitabl.app.usecase.team.getteams;

import java.util.List;

import org.springframework.stereotype.Service;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.UseCase;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.usecase.team.shared.TeamDto;
import com.ligitabl.model.repo.TeamRepo;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class GetTeamsUseCase implements UseCase<Void, Either<UseCaseError, List<TeamDto>>> {
    private final TeamRepo teamRepo;

    @Override
    public Either<UseCaseError, List<TeamDto>> execute(Void unused) {
        return Either.right(TeamDto.listOf(teamRepo.findAll()));
    }
}
