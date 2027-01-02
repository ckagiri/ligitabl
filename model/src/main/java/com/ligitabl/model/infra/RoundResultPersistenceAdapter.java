package com.ligitabl.model.infra;

import static com.ligitabl.model.db.tables.TRoundResult.T_ROUND_RESULT;
import static com.ligitabl.model.db.tables.TRoundSubmission.T_ROUND_SUBMISSION;

import java.io.IOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.jooq.RecordMapper;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ligitabl.model.db.tables.records.RoundResultRecord;
import com.ligitabl.model.domain.prediction.ResultTeamRank;
import com.ligitabl.model.domain.prediction.RoundResult;
import com.ligitabl.model.query.GameweekResult;
import com.ligitabl.model.repo.RoundResultRepo;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class RoundResultPersistenceAdapter implements RoundResultRepo {
    private final DSLContext dsl;

    private static final RoundResultRecordMapper MAPPER = new RoundResultRecordMapper();
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Override
    public RoundResult save(RoundResult result) {
        if (result == null) {
            throw new IllegalArgumentException("RoundResult must not be null");
        }

        UUID id = result.getId() == null ? UUID.randomUUID() : result.getId();

        dsl.insertInto(T_ROUND_RESULT)
                .set(T_ROUND_RESULT.PK_ID, id)
                .set(T_ROUND_RESULT.FK_ROUND_SUBMISSION_ID, result.getRoundSubmissionId())
                .set(T_ROUND_RESULT.C_RANKINGS, writeRankings(result.getRankings()))
                .set(T_ROUND_RESULT.C_SCORE, result.getTotalScore())
                .set(T_ROUND_RESULT.C_ZEROES_COUNT, result.getZeroesCount())
                .set(T_ROUND_RESULT.C_SWAP_COUNT, result.getSwapCount())
                .set(T_ROUND_RESULT.C_LAST_SWAP_AT, toOffsetDateTime(result.getLastSwapAt()))
                .set(T_ROUND_RESULT.C_USER_VIEWED, result.isUserViewed())
                .onConflict(T_ROUND_RESULT.FK_ROUND_SUBMISSION_ID)
                .doUpdate()
                .set(T_ROUND_RESULT.C_RANKINGS, writeRankings(result.getRankings()))
                .set(T_ROUND_RESULT.C_SCORE, result.getTotalScore())
                .set(T_ROUND_RESULT.C_ZEROES_COUNT, result.getZeroesCount())
                .set(T_ROUND_RESULT.C_SWAP_COUNT, result.getSwapCount())
                .set(T_ROUND_RESULT.C_LAST_SWAP_AT, toOffsetDateTime(result.getLastSwapAt()))
                .set(T_ROUND_RESULT.C_USER_VIEWED, result.isUserViewed())
                .execute();

        return findByRoundSubmissionId(result.getRoundSubmissionId())
                .orElseThrow(() -> new NoSuchElementException("RoundResult not found after save"));
    }

    @Override
    public Optional<RoundResult> findByRoundSubmissionId(UUID submissionId) {
        var record = dsl.selectFrom(T_ROUND_RESULT)
                .where(T_ROUND_RESULT.FK_ROUND_SUBMISSION_ID.eq(submissionId))
                .fetchOne();

        return Optional.ofNullable(MAPPER.map(record));
    }

    @Override
    public List<RoundResult> findBySeasonAndRoundPositionRange(UUID seasonId, int fromRound, int toRound) {
        return queryByRange(null, seasonId, fromRound, toRound);
    }

    @Override
    public List<RoundResult> findByUserAndSeasonAndRoundPositionRange(
            UUID userId, UUID seasonId, int fromRound, int toRound) {
        return queryByRange(userId, seasonId, fromRound, toRound);
    }

    // userId is optional — null means all users in the season
    private List<RoundResult> queryByRange(UUID userId, UUID seasonId, int fromRound, int toRound) {
        var condition = T_ROUND_SUBMISSION
                .FK_SEASON_ID
                .eq(seasonId)
                .and(T_ROUND_SUBMISSION.C_ROUND_POSITION.between(fromRound, toRound));
        if (userId != null) {
            condition = condition.and(T_ROUND_SUBMISSION.FK_USER_ID.eq(userId));
        }
        return dsl
                .select(T_ROUND_RESULT.fields())
                .from(T_ROUND_RESULT)
                .join(T_ROUND_SUBMISSION)
                .on(T_ROUND_RESULT.FK_ROUND_SUBMISSION_ID.eq(T_ROUND_SUBMISSION.PK_ID))
                .where(condition)
                .fetchInto(RoundResultRecord.class)
                .stream()
                .map(MAPPER::map)
                .toList();
    }

    @Override
    public Optional<RoundResult> findByUserAndSeasonAndRound(UUID userId, UUID seasonId, int roundPosition) {
        var record = dsl.select(T_ROUND_RESULT.fields())
                .from(T_ROUND_RESULT)
                .join(T_ROUND_SUBMISSION)
                .on(T_ROUND_RESULT.FK_ROUND_SUBMISSION_ID.eq(T_ROUND_SUBMISSION.PK_ID))
                .where(T_ROUND_SUBMISSION
                        .FK_USER_ID
                        .eq(userId)
                        .and(T_ROUND_SUBMISSION.FK_SEASON_ID.eq(seasonId))
                        .and(T_ROUND_SUBMISSION.C_ROUND_POSITION.eq(roundPosition)))
                .fetchOneInto(RoundResultRecord.class);

        return Optional.ofNullable(MAPPER.map(record));
    }

    @Override
    public List<GameweekResult> findGameweekResults(UUID userId, UUID seasonId, int toRound) {
        return dsl.select(T_ROUND_SUBMISSION.C_ROUND_POSITION)
                .select(T_ROUND_RESULT.fields())
                .from(T_ROUND_RESULT)
                .join(T_ROUND_SUBMISSION)
                .on(T_ROUND_RESULT.FK_ROUND_SUBMISSION_ID.eq(T_ROUND_SUBMISSION.PK_ID))
                .where(T_ROUND_SUBMISSION
                        .FK_USER_ID
                        .eq(userId)
                        .and(T_ROUND_SUBMISSION.FK_SEASON_ID.eq(seasonId))
                        .and(T_ROUND_SUBMISSION.C_ROUND_POSITION.le(toRound)))
                .orderBy(T_ROUND_SUBMISSION.C_ROUND_POSITION)
                .fetch(row -> new GameweekResult(
                        row.get(T_ROUND_SUBMISSION.C_ROUND_POSITION), MAPPER.map(row.into(T_ROUND_RESULT))));
    }

    @Override
    public Optional<RoundResult> findLatestByUserAndSeason(UUID userId, UUID seasonId) {
        var record = dsl.select(T_ROUND_RESULT.fields())
                .from(T_ROUND_RESULT)
                .join(T_ROUND_SUBMISSION)
                .on(T_ROUND_RESULT.FK_ROUND_SUBMISSION_ID.eq(T_ROUND_SUBMISSION.PK_ID))
                .where(T_ROUND_SUBMISSION.FK_USER_ID.eq(userId).and(T_ROUND_SUBMISSION.FK_SEASON_ID.eq(seasonId)))
                .orderBy(T_ROUND_SUBMISSION.C_ROUND_POSITION.desc())
                .limit(1)
                .fetchOneInto(RoundResultRecord.class);

        return Optional.ofNullable(MAPPER.map(record));
    }

    @Override
    public void deleteByUserId(UUID userId) {
        dsl.deleteFrom(T_ROUND_RESULT)
                .where(T_ROUND_RESULT.FK_ROUND_SUBMISSION_ID.in(dsl.select(T_ROUND_SUBMISSION.PK_ID)
                        .from(T_ROUND_SUBMISSION)
                        .where(T_ROUND_SUBMISSION.FK_USER_ID.eq(userId))))
                .execute();
    }

    private static List<ResultTeamRank> readRankings(JSONB jsonb) {
        if (jsonb == null) {
            return List.of();
        }
        try {
            return OBJECT_MAPPER.readValue(jsonb.data(), new TypeReference<List<ResultTeamRank>>() {});
        } catch (IOException e) {
            throw new IllegalStateException("Failed to deserialize round result rankings JSON", e);
        }
    }

    private static JSONB writeRankings(List<ResultTeamRank> rankings) {
        try {
            String json = OBJECT_MAPPER.writeValueAsString(rankings == null ? List.of() : rankings);
            return JSONB.valueOf(json);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to serialize round result rankings JSON", e);
        }
    }

    private static Instant toInstant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime toOffsetDateTime(Instant value) {
        return value == null ? null : OffsetDateTime.ofInstant(value, ZoneOffset.UTC);
    }

    private static class RoundResultRecordMapper implements RecordMapper<RoundResultRecord, RoundResult> {
        @Override
        public RoundResult map(RoundResultRecord record) {
            if (record == null) {
                return null;
            }

            return RoundResult.builder()
                    .id(record.getId())
                    .roundSubmissionId(record.getRoundSubmissionId())
                    .rankings(readRankings(record.getRankings()))
                    .totalScore(record.getScore())
                    .zeroesCount(record.getZeroesCount())
                    .swapCount(record.getSwapCount())
                    .lastSwapAt(toInstant(record.getLastSwapAt()))
                    .userViewed(Boolean.TRUE.equals(record.getUserViewed()))
                    .build();
        }
    }
}
