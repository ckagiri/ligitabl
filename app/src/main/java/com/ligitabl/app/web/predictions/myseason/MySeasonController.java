package com.ligitabl.app.web.predictions.myseason;

import java.security.Principal;
import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ligitabl.app.auth.security.WebUserDetails;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.shared.exceptions.UseCaseErrorStatus;
import com.ligitabl.app.usecase.prediction.getmyseason.Gameweek;
import com.ligitabl.app.usecase.prediction.getmyseason.GameweekSplit;
import com.ligitabl.app.usecase.prediction.getmyseason.GetMySeasonQuery;
import com.ligitabl.app.usecase.prediction.getmyseason.GetMySeasonUseCase;
import com.ligitabl.app.usecase.prediction.getmyseason.MySeason;
import com.ligitabl.app.web.shared.security.WebSecurity;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/** My Season: charts of the signed-in player's own gameweeks. */
@Controller
@RequiredArgsConstructor
public class MySeasonController {

    private final GetMySeasonUseCase getMySeasonUseCase;
    private final ObjectMapper objectMapper;

    @GetMapping("/my-table/season")
    public String page(
            @RequestParam(required = false) Integer from,
            @RequestParam(required = false) Integer to,
            Principal principal,
            Model model,
            HttpServletResponse response) {
        WebUserDetails user = WebSecurity.resolveUser(principal);
        if (user == null) {
            return "redirect:/my-table";
        }
        return getMySeasonUseCase
                .execute(new GetMySeasonQuery(user.getUserId(), from, to))
                .fold(error -> showError(error, model, response), season -> showSeason(season, model));
    }

    private String showSeason(MySeason season, Model model) {
        model.addAttribute("season", season);
        if (!season.isEmpty()) {
            PointsChart chart = PointsChart.of(season.gameweeks(), season.maxScore());
            model.addAttribute("chart", chart);
            model.addAttribute("pointsJson", toJson(chart.points()));
            model.addAttribute("bandRows", TrendRow.bands(season));
            model.addAttribute("costliestRows", TrendRow.teamsByPointsLost(season, season.costliestTeams()));
            model.addAttribute("bestKnownRows", TrendRow.teamsByPerfects(season, season.bestKnownTeams()));
            model.addAttribute("allTeamRows", TrendRow.teamsByPointsLost(season, season.teams()));
            addColumnLabels(season, model);
        }
        return "my-season";
    }

    private static void addColumnLabels(MySeason season, Model model) {
        List<Gameweek> gameweeks = season.compared();
        GameweekSplit split = season.split();
        if (split.isComparable()) {
            model.addAttribute("earlierLabel", rangeLabel(gameweeks.subList(0, split.earlier())));
        }
        model.addAttribute("recentLabel", rangeLabel(gameweeks.subList(split.earlier(), gameweeks.size())));
    }

    private static String rangeLabel(List<Gameweek> gameweeks) {
        int from = gameweeks.getFirst().round();
        int to = gameweeks.getLast().round();
        return from == to ? "GW" + from : "GW" + from + "–" + to;
    }

    private String toJson(List<PointsChart.Point> points) {
        try {
            return objectMapper.writeValueAsString(points);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize the points chart", e);
        }
    }

    private static String showError(UseCaseError error, Model model, HttpServletResponse response) {
        response.setStatus(UseCaseErrorStatus.of(error).value());
        model.addAttribute("error", error.getMessage());
        return "error";
    }
}
