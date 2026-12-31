package com.ligitabl.app.ui.testdata;

import java.util.List;

import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;

import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.ResultTeamRank;
import com.ligitabl.model.domain.prediction.RoundResult;
import com.ligitabl.model.domain.prediction.RoundSubmission;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.repo.RoundResultRepo;
import com.ligitabl.model.repo.RoundSubmissionRepo;

import lombok.RequiredArgsConstructor;
import lombok.Setter;

/**
 * A round scored for one player: their table against standings in baseline order. Written directly,
 * without finalizing the round, because scoring is not what these tests check.
 * {@link #setTotalScore} replaces the score but not the table or the zeroes, so one player can lead
 * one board and trail on another.
 */
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@RequiredArgsConstructor
@Setter
public class RoundResultBuilder {

    private final RoundSubmissionRepo submissionRepo;
    private final RoundResultRepo resultRepo;

    private SeasonPrediction prediction;
    private int round;
    private Integer totalScore;
    private int swapCount;

    public RoundResultBuilder with(SeasonPrediction owner) {
        return setPrediction(owner);
    }

    public RoundResultBuilder withRound(int position) {
        return setRound(position);
    }

    public RoundResult build() {
        List<TeamRank> table = TeamRank.inPositionOrder(prediction.getCurrentRankings());
        RoundSubmission submission = submissionRepo.save(RoundSubmission.builder()
                .userId(prediction.getUserId())
                .seasonId(prediction.getSeasonId())
                .seasonPredictionId(prediction.getId())
                .roundPosition(round)
                .rankings(table)
                .build());
        List<ResultTeamRank> ranks =
                table.stream().map(RoundResultBuilder::againstBaseline).toList();
        int hits = ranks.stream().mapToInt(ResultTeamRank::getHit).sum();
        return resultRepo.save(RoundResult.builder()
                .roundSubmissionId(submission.getId())
                .rankings(ranks)
                .swapCount(swapCount)
                .lastSwapAt(prediction.latestSwapAt(round))
                .totalScore(totalScore != null ? totalScore : Teams.maxHitPoints() - hits)
                .zeroesCount(
                        (int) ranks.stream().filter(rank -> rank.getHit() == 0).count())
                .build());
    }

    private static ResultTeamRank againstBaseline(TeamRank predicted) {
        int actual = Teams.baseline().stream()
                .filter(team -> team.getCode().equals(predicted.getCode()))
                .findFirst()
                .orElseThrow()
                .getPosition();
        return new ResultTeamRank(predicted, actual, Math.abs(predicted.getPosition() - actual));
    }
}
