package com.ligitabl.app.usecase.prediction.latestresult;

import java.util.UUID;

import org.springframework.stereotype.Service;

import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.errors.NotFoundError;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.model.repo.RoundResultRepo;
import com.ligitabl.model.repo.SeasonRepo;

import lombok.AllArgsConstructor;

@Service
@AllArgsConstructor
public class DismissResultBannerUseCase {
    private final SeasonRepo seasonRepo;
    private final RoundResultRepo roundResultRepo;
    private final CompetitionDefaults competitionDefaults;

    public Either<UseCaseError, Void> execute(UUID userId, int round) {
        var roundResult = seasonRepo
                .findActiveSeason(competitionDefaults.defaultCompetitionSlug())
                .flatMap(season -> roundResultRepo.findByUserAndSeasonAndRound(userId, season.getId(), round));

        if (roundResult.isEmpty()) {
            return Either.left(new NotFoundError("RoundResult", "round", round));
        }

        var result = roundResult.get();
        result.markViewed();
        roundResultRepo.save(result);

        return Either.right(null);
    }
}
