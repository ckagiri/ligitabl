package com.ligitabl.model.infra;

import static com.ligitabl.model.db.tables.TContest.T_CONTEST;
import static com.ligitabl.model.db.tables.TEntry.T_ENTRY;
import static com.ligitabl.model.db.tables.TRoundResult.T_ROUND_RESULT;
import static com.ligitabl.model.db.tables.TRoundSubmission.T_ROUND_SUBMISSION;
import static org.jooq.impl.DSL.greatest;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.impl.DSL;

import com.ligitabl.model.db.tables.records.EntryRecord;
import com.ligitabl.model.domain.contest.Entry;
import com.ligitabl.model.repo.EntryRepo;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class EntryPersistenceAdapter implements EntryRepo {

    private final DSLContext dsl;

    @Override
    public Entry save(Entry entry) {
        if (entry.getUserId() == null) {
            throw new IllegalArgumentException("Entry.userId must not be null");
        }
        if (entry.getContestId() == null) {
            throw new IllegalArgumentException("Entry.contestId must not be null");
        }

        // c_joined_at is a real event timestamp for this join/rejoin action — set explicitly here
        // (not a DB default), since every call to save() is itself a join or rejoin.
        OffsetDateTime now = OffsetDateTime.now();
        dsl.insertInto(T_ENTRY)
                .set(T_ENTRY.FK_USER_ID, entry.getUserId())
                .set(T_ENTRY.FK_CONTEST_ID, entry.getContestId())
                .set(T_ENTRY.C_JOINED_AT_ROUND, entry.getJoinedAtRound())
                .set(T_ENTRY.C_JOINED_AT, now)
                .onConflict(T_ENTRY.FK_USER_ID, T_ENTRY.FK_CONTEST_ID)
                .doUpdate()
                .set(T_ENTRY.C_JOINED_AT_ROUND, entry.getJoinedAtRound())
                .set(T_ENTRY.C_JOINED_AT, now)
                .set(T_ENTRY.C_REMOVED_AT_ROUND, (Integer) null)
                .set(T_ENTRY.C_REMOVED_AT, (OffsetDateTime) null)
                .execute();

        if (entry.getId() != null) {
            return entry;
        }
        return entry.toBuilder()
                .id(syntheticId(entry.getUserId(), entry.getContestId()))
                .build();
    }

    @Override
    public Optional<Entry> findByUserAndContest(UUID userId, UUID contestId) {
        var record = dsl.selectFrom(T_ENTRY)
                .where(T_ENTRY.FK_USER_ID.eq(userId).and(T_ENTRY.FK_CONTEST_ID.eq(contestId)))
                .fetchOne();

        return Optional.ofNullable(map(record));
    }

    @Override
    public List<Entry> findByContestId(UUID contestId) {
        return dsl.selectFrom(T_ENTRY)
                .where(T_ENTRY.FK_CONTEST_ID.eq(contestId))
                .fetch()
                .map(this::map);
    }

    @Override
    public List<Entry> findByUserId(UUID userId) {
        return dsl.selectFrom(T_ENTRY)
                .where(T_ENTRY.FK_USER_ID.eq(userId))
                .fetch()
                .map(this::map);
    }

    @Override
    public int countActiveByContestId(UUID contestId) {
        return dsl.fetchCount(dsl.selectOne()
                .from(T_ENTRY)
                .where(T_ENTRY.FK_CONTEST_ID.eq(contestId))
                .and(T_ENTRY.C_REMOVED_AT_ROUND.isNull()));
    }

    @Override
    public Map<UUID, Integer> countActiveByContestIds(List<UUID> contestIds) {
        if (contestIds.isEmpty()) return Map.of();

        var countField = DSL.count();
        return dsl.select(T_ENTRY.FK_CONTEST_ID, countField)
                .from(T_ENTRY)
                .where(T_ENTRY.FK_CONTEST_ID.in(contestIds))
                .and(T_ENTRY.C_REMOVED_AT_ROUND.isNull())
                .groupBy(T_ENTRY.FK_CONTEST_ID)
                .fetchMap(T_ENTRY.FK_CONTEST_ID, countField);
    }

    @Override
    public void softRemove(UUID userId, UUID contestId, int removedAtRound) {
        dsl.update(T_ENTRY)
                .set(T_ENTRY.C_REMOVED_AT_ROUND, removedAtRound)
                .set(T_ENTRY.C_REMOVED_AT, OffsetDateTime.now())
                .where(T_ENTRY.FK_USER_ID.eq(userId))
                .and(T_ENTRY.FK_CONTEST_ID.eq(contestId))
                .execute();
    }

    @Override
    public void copyActiveEntries(UUID fromContestId, UUID toContestId, int joinedAtRound) {
        dsl.insertInto(T_ENTRY, T_ENTRY.FK_USER_ID, T_ENTRY.FK_CONTEST_ID, T_ENTRY.C_JOINED_AT_ROUND)
                .select(dsl.select(T_ENTRY.FK_USER_ID, DSL.val(toContestId), DSL.val(joinedAtRound))
                        .from(T_ENTRY)
                        .where(T_ENTRY.FK_CONTEST_ID.eq(fromContestId))
                        .and(T_ENTRY.C_REMOVED_AT_ROUND.isNull()))
                .execute();
    }

    @Override
    public void deleteByUserAndContest(UUID userId, UUID contestId) {
        dsl.deleteFrom(T_ENTRY)
                .where(T_ENTRY.FK_USER_ID.eq(userId))
                .and(T_ENTRY.FK_CONTEST_ID.eq(contestId))
                .execute();
    }

    @Override
    public void deleteByContestId(UUID contestId) {
        dsl.deleteFrom(T_ENTRY).where(T_ENTRY.FK_CONTEST_ID.eq(contestId)).execute();
    }

    @Override
    public void deleteByUserId(UUID userId) {
        dsl.deleteFrom(T_ENTRY).where(T_ENTRY.FK_USER_ID.eq(userId)).execute();
    }

    @Override
    public boolean hasAnyScore(UUID userId, UUID contestId) {
        return dsl.fetchExists(dsl.selectOne()
                .from(T_ROUND_SUBMISSION)
                .join(T_ROUND_RESULT)
                .on(T_ROUND_RESULT.FK_ROUND_SUBMISSION_ID.eq(T_ROUND_SUBMISSION.PK_ID))
                .join(T_ENTRY)
                .on(T_ENTRY.FK_USER_ID.eq(T_ROUND_SUBMISSION.FK_USER_ID))
                .join(T_CONTEST)
                .on(T_CONTEST
                        .PK_ID
                        .eq(T_ENTRY.FK_CONTEST_ID)
                        .and(T_CONTEST.FK_SEASON_ID.eq(T_ROUND_SUBMISSION.FK_SEASON_ID)))
                .where(T_ROUND_SUBMISSION.FK_USER_ID.eq(userId))
                .and(T_ENTRY.FK_CONTEST_ID.eq(contestId))
                .and(T_ROUND_SUBMISSION.C_ROUND_POSITION.ge(
                        greatest(T_ENTRY.C_JOINED_AT_ROUND, T_CONTEST.C_FROM_ROUND_POSITION)))
                .and(T_ROUND_SUBMISSION.C_ROUND_POSITION.le(T_CONTEST.C_TO_ROUND_POSITION)));
    }

    private Entry map(EntryRecord record) {
        if (record == null) {
            return null;
        }

        return Entry.builder()
                .id(syntheticId(record.getUserId(), record.getContestId()))
                .userId(record.getUserId())
                .contestId(record.getContestId())
                .joinedAtRound(record.getJoinedAtRound() != null ? record.getJoinedAtRound() : 0)
                .removedAtRound(record.getRemovedAtRound())
                .joinedAt(record.getJoinedAt())
                .removedAt(record.getRemovedAt())
                .build();
    }

    private static UUID syntheticId(UUID userId, UUID contestId) {
        return UUID.nameUUIDFromBytes(("entry:" + userId + ":" + contestId).getBytes(StandardCharsets.UTF_8));
    }
}
