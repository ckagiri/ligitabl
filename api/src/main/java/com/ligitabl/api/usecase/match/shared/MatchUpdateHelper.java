package com.ligitabl.api.usecase.match.shared;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import com.ligitabl.api.usecase.shared.matchfeed.FeedMatch;
import com.ligitabl.model.domain.league.Match;
import com.ligitabl.model.domain.league.MatchStatus;

import io.sentry.Sentry;
import lombok.extern.slf4j.Slf4j;

@Component
@Slf4j
public class MatchUpdateHelper {

    /** Report each regressed match once per JVM; the sync polls every minute while the API is stale. */
    private final Set<Integer> regressionsReported = ConcurrentHashMap.newKeySet();

    /**
     * Applies feed data to an existing match. Returns true if any field changed.
     */
    public boolean applyUpdate(Match existing, FeedMatch feedMatch) {
        var newStatus = feedMatch.status();

        // football-data can report a result FINISHED, then flip it back to TIMED with null scores.
        // A finished match never legitimately restarts, so treat that as stale data.
        if (existing.getStatus() == MatchStatus.FINISHED
                && (newStatus == MatchStatus.SCHEDULED || newStatus == MatchStatus.LIVE)) {
            if (existing.getClientId() != null && regressionsReported.add(existing.getClientId())) {
                log.warn(
                        "Ignoring feed regression FINISHED -> {} for match clientId={}",
                        newStatus,
                        existing.getClientId());
                Sentry.captureMessage(
                        "Match feed regressed FINISHED match " + existing.getClientId() + " to " + newStatus);
            }
            return false;
        }

        boolean statusChanged = existing.getStatus() != newStatus;
        boolean scoreChanged = hasScoreChanged(existing, feedMatch);
        boolean kickoffChanged = hasKickoffChanged(existing, feedMatch.kickoff());
        boolean minuteChanged = !Objects.equals(existing.getMinute(), feedMatch.minute());
        boolean injuryTimeChanged = !Objects.equals(existing.getInjuryTime(), feedMatch.injuryTime());

        if (!statusChanged && !scoreChanged && !kickoffChanged && !minuteChanged && !injuryTimeChanged) {
            return false;
        }

        existing.updateFromFeed(newStatus, feedMatch.minute(), feedMatch.injuryTime());
        if (kickoffChanged) {
            existing.changeKickOff(feedMatch.kickoff());
        }
        if (feedMatch.matchday() != null) {
            existing.moveToMatchday(feedMatch.matchday());
        }
        applyScore(existing, feedMatch);

        return true;
    }

    private boolean hasKickoffChanged(Match existing, OffsetDateTime apiKickoff) {
        var existingKickoff = existing.getKickOff();
        if (existingKickoff == null || apiKickoff == null) {
            return existingKickoff != apiKickoff;
        }
        boolean dateChanged = !existingKickoff.toLocalDate().equals(apiKickoff.toLocalDate());
        boolean timeChanged = !existingKickoff.toLocalTime().equals(apiKickoff.toLocalTime());
        return dateChanged || timeChanged;
    }

    private boolean hasScoreChanged(Match existing, FeedMatch feedMatch) {
        if (!hasScore(feedMatch)) return false;
        var existingScore = existing.getScore();
        if (existingScore == null) return true;
        return existingScore.getHomeGoals() != feedMatch.homeGoals()
                || existingScore.getAwayGoals() != feedMatch.awayGoals();
    }

    private void applyScore(Match existing, FeedMatch feedMatch) {
        if (hasScore(feedMatch)) {
            existing.recordScore(feedMatch.homeGoals(), feedMatch.awayGoals());
        }
    }

    private static boolean hasScore(FeedMatch feedMatch) {
        return feedMatch.homeGoals() != null && feedMatch.awayGoals() != null;
    }
}
