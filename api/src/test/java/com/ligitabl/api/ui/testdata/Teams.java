package com.ligitabl.api.ui.testdata;

import java.util.List;
import java.util.stream.IntStream;

import com.ligitabl.model.domain.league.Team;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.league.TeamSlug;
import com.ligitabl.model.repo.TeamRepo;

import lombok.RequiredArgsConstructor;

/** The eight teams every test season has, in baseline order: enough to make more than five net swaps. */
@RequiredArgsConstructor
public class Teams {

    public static final String MCI = "MCI";
    public static final String ARS = "ARS";
    public static final String LIV = "LIV";
    public static final String CHE = "CHE";
    public static final String TOT = "TOT";
    public static final String NEW = "NEW";
    public static final String AVL = "AVL";
    public static final String EVE = "EVE";

    private static final List<String> BASELINE = List.of(MCI, ARS, LIV, CHE, TOT, NEW, AVL, EVE);

    private final TeamRepo teamRepo;

    static List<TeamRank> ranked(List<String> codes) {
        return IntStream.range(0, codes.size())
                .mapToObj(i -> TeamRank.of(codes.get(i), i + 1))
                .toList();
    }

    static List<TeamRank> baseline() {
        return ranked(BASELINE);
    }

    /** The score for a perfect table: the most hits this many teams can collect. */
    static int maxHitPoints() {
        return BASELINE.size() * BASELINE.size() / 2;
    }

    List<Team> createAll() {
        return BASELINE.stream().map(this::create).toList();
    }

    private Team create(String code) {
        return teamRepo.create(Team.builder()
                .clientId(Seq.next())
                .name(code + " Football Club")
                .shortName(code + " FC")
                .shorterName(code)
                .slug(TeamSlug.of(code.toLowerCase()))
                .tla(code)
                .build());
    }
}
