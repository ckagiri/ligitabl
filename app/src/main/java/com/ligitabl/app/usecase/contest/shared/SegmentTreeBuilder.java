package com.ligitabl.app.usecase.contest.shared;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;

import com.ligitabl.model.domain.contest.Contest;
import com.ligitabl.model.domain.league.Competition;
import com.ligitabl.model.domain.league.PhaseRules;
import com.ligitabl.model.domain.league.PhaseType;
import com.ligitabl.model.domain.league.RoundSpan;
import com.ligitabl.model.query.RoundDateRange;
import com.ligitabl.model.repo.MatchRepo;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class SegmentTreeBuilder {

    private final MatchRepo matchRepo;
    private final ContestRankResolver contestRankResolver;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);

    /**
     * Builds a segment tree for the contest's round window.
     *
     * Exactly one sprint  → root IS the sprint (no children).
     * Exactly one quarter → root IS the quarter; sprints are direct children.
     * Anything else       → root "Overall" → quarters → sprints. A sprint whose quarter isn't
     *                       wholly in the window sits directly under "Overall".
     *
     * Only live nodes are ranked, so at most 3: root, current quarter, current sprint.
     */
    public List<SegmentNodeDto> build(Contest contest, Competition competition, UUID userId, int currentPosition) {

        if (competition == null || competition.getPhases() == null) return List.of();

        Map<Integer, RoundDateRange> dateRanges = matchRepo.groupRoundDateRangesBySeason(contest.getSeasonId());

        List<RoundSpan> phases = competition.getPhases();
        int from = contest.getFromRoundPosition();
        int to = contest.getToRoundPosition();

        List<RoundSpan> sprints = within(from, to, PhaseRules.sprintsOf(phases));
        if (sprints.isEmpty()) return List.of();

        Function<RoundSpan, SegmentNodeDto> sprintNode =
                sprint -> buildNode(contest, sprint, userId, currentPosition, dateRanges, List.of());
        Function<RoundSpan, SegmentNodeDto> quarterNode = quarter -> buildNode(
                contest,
                quarter,
                userId,
                currentPosition,
                dateRanges,
                within(quarter.getFrom(), quarter.getTo(), sprints).stream()
                        .map(sprintNode)
                        .toList());

        RoundSpan only = PhaseRules.sprintOrQuarterSpanning(phases, from, to).orElse(null);
        if (only != null) {
            return List.of((only.getType() == PhaseType.SPRINT ? sprintNode : quarterNode).apply(only));
        }

        List<RoundSpan> quarters = within(from, to, PhaseRules.quartersOf(phases));
        Stream<RoundSpan> looseSprints = sprints.stream()
                .filter(s -> quarters.stream().noneMatch(q -> q.getFrom() <= s.getFrom() && s.getTo() <= q.getTo()));
        List<SegmentNodeDto> children = Stream.concat(quarters.stream(), looseSprints)
                .sorted(Comparator.comparingInt(RoundSpan::getFrom))
                .map(p -> (p.getType() == PhaseType.SPRINT ? sprintNode : quarterNode).apply(p))
                .toList();

        RoundSpan contestWindow = RoundSpan.builder()
                .code("overall")
                .name("Overall")
                .from(from)
                .to(to)
                .build();
        return List.of(buildNode(contest, contestWindow, userId, currentPosition, dateRanges, children));
    }

    private static List<RoundSpan> within(int from, int to, List<RoundSpan> phases) {
        return phases.stream()
                .filter(p -> p.getFrom() >= from && p.getTo() <= to)
                .sorted(Comparator.comparingInt(RoundSpan::getFrom))
                .toList();
    }

    public String contestDateLabel(UUID seasonId, int from, int to) {
        Map<Integer, RoundDateRange> dateRanges = matchRepo.groupRoundDateRangesBySeason(seasonId);
        RoundDateRange startRange = dateRanges.get(from);
        RoundDateRange endRange = dateRanges.get(to);
        if (startRange == null || endRange == null) return "";
        return format(startRange.firstKickoff()) + " – " + format(endRange.lastKickoff());
    }

    private SegmentNodeDto buildNode(
            Contest contest,
            RoundSpan span,
            UUID userId,
            int currentPosition,
            Map<Integer, RoundDateRange> dateRanges,
            List<SegmentNodeDto> children) {
        String id = span.getCode();
        String nodeType = children.isEmpty() ? "SPRINT" : (id.equals("overall") ? "OVERALL" : "QUARTER");
        Integer rank =
                isLive(span, currentPosition) ? computeRank(contest, span.getFrom(), span.getTo(), userId) : null;
        return SegmentNodeDto.builder()
                .id(id)
                .label(span.getName())
                .gwLabel(gwLabel(span))
                .dateLabel(dateLabel(span, dateRanges))
                .status(deriveStatus(span, currentPosition))
                .nodeType(nodeType)
                .rank(rank)
                .isTopTen(rank != null && rank <= 10)
                .children(children)
                .build();
    }

    private Integer computeRank(Contest contest, int from, int to, UUID userId) {
        return contestRankResolver
                .resolve(contest.getId(), contest.getSeasonId(), from, to, userId)
                .position();
    }

    private String deriveStatus(RoundSpan span, int currentPosition) {
        return PhaseRules.deriveStatus(span.getFrom(), span.getTo(), currentPosition);
    }

    private boolean isLive(RoundSpan span, int currentPosition) {
        return currentPosition >= span.getFrom() && currentPosition <= span.getTo();
    }

    private String gwLabel(RoundSpan span) {
        if (span.getFrom() == span.getTo()) return "GW " + span.getFrom();
        return "GW " + span.getFrom() + "–" + span.getTo();
    }

    private String dateLabel(RoundSpan span, Map<Integer, RoundDateRange> dateRanges) {
        RoundDateRange startRange = dateRanges.get(span.getFrom());
        RoundDateRange endRange = dateRanges.get(span.getTo());
        if (startRange == null || endRange == null) return "";
        return format(startRange.firstKickoff()) + " – " + format(endRange.lastKickoff());
    }

    private String format(OffsetDateTime dt) {
        return dt.format(DATE_FMT);
    }
}
