package com.ligitabl.app.usecase.team.updateteam;

import org.springframework.stereotype.Service;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.UseCase;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.shared.errors.UseCaseErrors;
import com.ligitabl.app.shared.validation.RequestValidator;
import com.ligitabl.app.usecase.team.shared.TeamDto;
import com.ligitabl.app.usecase.team.shared.TeamMapper;
import com.ligitabl.model.repo.TeamRepo;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class UpdateTeamUseCase implements UseCase<UpdateTeamCommand, Either<UseCaseError, TeamDto>> {
    private final RequestValidator requestValidator;
    private final TeamMapper mapper;
    private final TeamUpdateGuard teamUpdateGuard;
    private final TeamRepo teamRepo;

    @Override
    public Either<UseCaseError, TeamDto> execute(UpdateTeamCommand command) {
        return requestValidator
                .validate(command)
                .flatMap(Either.catching(mapper::toEntity, UseCaseErrors::fromException))
                .flatMap(teamUpdateGuard::validate)
                .map(teamRepo::update)
                .map(TeamDto::from);
    }
}
