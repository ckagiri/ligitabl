package com.ligitabl.model.domain.prediction;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.ligitabl.model.domain.league.TeamRank;

class RoundResultTest {

    @ParameterizedTest(name = "{0} off")
    @CsvSource({
        "0, 1, 0, 0, 0",
        "1, 0, 1, 0, 0",
        "2, 0, 0, 1, 0",
        "3, 0, 0, 1, 0",
        "4, 0, 0, 0, 1",
        "5, 0, 0, 0, 1",
    })
    void hitDistribution_bandsEachHit(int hit, int perfect, int closeCalls, int nearMisses, int bigMisses) {
        assertThat(resultWithHits(hit).hitDistribution())
                .isEqualTo(new HitDistribution(perfect, closeCalls, nearMisses, bigMisses));
    }

    @Test
    void hitDistribution_countsEveryTeam() {
        assertThat(resultWithHits(0, 1, 1, 2, 3, 3, 4, 5, 9, 19).hitDistribution())
                .isEqualTo(new HitDistribution(1, 2, 3, 4));
    }

    @Test
    void pointsLostByBand_addsUpToEveryPointLost() {
        RoundResult result = resultWithHits(0, 1, 1, 2, 3, 3, 4, 5, 9, 19);

        assertThat(result.pointsLostByBand()).isEqualTo(new HitDistribution(0, 2, 8, 37));
        assertThat(result.getTotalHits()).isEqualTo(2 + 8 + 37);
    }

    private static RoundResult resultWithHits(int... hits) {
        List<ResultTeamRank> rankings = IntStream.of(hits)
                .mapToObj(hit -> ResultTeamRank.builder()
                        .ranking(TeamRank.of("ARS", 1))
                        .standingsPosition(1)
                        .hit(hit)
                        .build())
                .toList();
        return RoundResult.builder()
                .roundSubmissionId(UUID.randomUUID())
                .rankings(rankings)
                .build();
    }
}
