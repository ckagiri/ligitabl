package com.ligitabl.app.usecase.prediction.latestresult;

import java.util.UUID;

import org.springframework.stereotype.Service;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.errors.NotFoundError;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.model.repo.RoundResultRepo;

import lombok.AllArgsConstructor;

@Service
@AllArgsConstructor
public class DismissResultBannerUseCase {
    private final RoundResultRepo roundResultRepo;

    public Either<UseCaseError, Void> execute(UUID userId, int round) {
        var roundResult = roundResultRepo.findByUserAndRound(userId, round);

        if (roundResult.isEmpty()) {
            return Either.left(new NotFoundError("RoundResult", "round", round));
        }

        var result = roundResult.get();
        result.markViewed();
        roundResultRepo.save(result);

        return Either.right(null);
    }
}
