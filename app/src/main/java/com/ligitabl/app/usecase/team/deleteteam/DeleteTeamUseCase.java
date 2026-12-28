package com.ligitabl.app.usecase.team.deleteteam;

import static com.ligitabl.app.shared.ValidationUtils.requireExists;

import org.springframework.stereotype.Service;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.Unit;
import com.ligitabl.app.shared.UseCase;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.shared.errors.UseCaseErrors;
import com.ligitabl.app.shared.validation.RequestValidator;
import com.ligitabl.model.repo.TeamRepo;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DeleteTeamUseCase implements UseCase<DeleteTeamCommand, Either<UseCaseError, Unit>> {
    private final RequestValidator requestValidator;
    private final TeamRepo teamRepo;

    @Override
    public Either<UseCaseError, Unit> execute(DeleteTeamCommand command) {
        return requestValidator
                .validate(command)
                .map(DeleteTeamCommand::getUuid)
                .flatMap(id -> requireExists(teamRepo.existsById(id), id, UseCaseErrors.notFound("Team", id)))
                .map(id -> {
                    teamRepo.delete(id);
                    return Unit.INSTANCE;
                });
    }
}
