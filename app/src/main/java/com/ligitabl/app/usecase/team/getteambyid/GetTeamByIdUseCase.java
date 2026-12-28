package com.ligitabl.app.usecase.team.getteambyid;

import static com.ligitabl.app.shared.ValidationUtils.requireFound;

import org.springframework.stereotype.Service;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.UseCase;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.shared.errors.UseCaseErrors;
import com.ligitabl.app.shared.validation.RequestValidator;
import com.ligitabl.app.usecase.team.shared.TeamDto;
import com.ligitabl.model.repo.TeamRepo;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class GetTeamByIdUseCase implements UseCase<GetTeamByIdQuery, Either<UseCaseError, TeamDto>> {
    private final RequestValidator requestValidator;
    private final TeamRepo teamRepo;

    @Override
    public Either<UseCaseError, TeamDto> execute(GetTeamByIdQuery query) {
        return requestValidator
                .validate(query)
                .map(GetTeamByIdQuery::getUuid)
                .flatMap(id -> requireFound(teamRepo.findById(id), UseCaseErrors.notFound("Team", id)))
                .map(TeamDto::from);
    }
}
