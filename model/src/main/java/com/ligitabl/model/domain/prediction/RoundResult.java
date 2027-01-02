package com.ligitabl.model.domain.prediction;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.IntUnaryOperator;

import com.ligitabl.model.domain.AbstractModel;

import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.SuperBuilder;

@Getter
@ToString
@SuperBuilder(toBuilder = true)
public class RoundResult extends AbstractModel<UUID> {
    @NotNull
    private UUID roundSubmissionId;

    @NotNull
    private List<ResultTeamRank> rankings;

    private int totalScore;

    private int zeroesCount;

    private int swapCount;

    /** {@link SeasonPrediction#latestSwapAt} when the round was first finalized. Later swaps don't move it. */
    private Instant lastSwapAt;

    @Builder.Default
    private boolean userViewed = false;

    private Instant createdAt;

    public int getTotalHits() {
        return rankings.stream().mapToInt(ResultTeamRank::getHit).sum();
    }

    public HitDistribution hitDistribution() {
        return byBand(hit -> 1);
    }

    /** The points lost to the picks in each band, rather than how many picks there were. */
    public HitDistribution pointsLostByBand() {
        return byBand(hit -> hit);
    }

    private HitDistribution byBand(IntUnaryOperator amount) {
        int perfect = 0;
        int closeCalls = 0;
        int nearMisses = 0;
        int bigMisses = 0;

        for (ResultTeamRank ranking : rankings) {
            int hit = ranking.getHit();
            if (hit == 0) {
                perfect += amount.applyAsInt(hit);
            } else if (hit == 1) {
                closeCalls += amount.applyAsInt(hit);
            } else if (hit <= 3) {
                nearMisses += amount.applyAsInt(hit);
            } else {
                bigMisses += amount.applyAsInt(hit);
            }
        }

        return new HitDistribution(perfect, closeCalls, nearMisses, bigMisses);
    }

    /** The user dismissed the result banner. */
    public void markViewed() {
        userViewed = true;
    }

    /** The user brought the result banner back. */
    public void markUnviewed() {
        userViewed = false;
    }
}
