package com.ligitabl.app.web.contest.createcontest;

import java.security.Principal;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.ligitabl.app.auth.security.WebUserDetails;
import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.usecase.contest.createprivatecontest.CreatePrivateContestCommand;
import com.ligitabl.app.usecase.contest.createprivatecontest.CreatePrivateContestError;
import com.ligitabl.app.usecase.contest.createprivatecontest.CreatePrivateContestUseCase;
import com.ligitabl.app.usecase.contest.shared.ContestSupport;
import com.ligitabl.app.usecase.shared.season.SeasonPredictionSupport;
import com.ligitabl.app.web.shared.security.WebSecurity;

import lombok.RequiredArgsConstructor;

@Controller
@RequestMapping("/contests")
@RequiredArgsConstructor
public class CreateContestController {

    private final CreatePrivateContestUseCase createPrivateContestUseCase;
    private final ContestSupport contestSupport;
    private final CompetitionDefaults competitionDefaults;
    private final SeasonPredictionSupport seasonPredictionSupport;

    @GetMapping("/create")
    public String createForm(Model model, Principal principal) {
        WebUserDetails user = WebSecurity.resolveUser(principal);
        if (user == null) return "redirect:/auth/login";

        boolean hasSeasonPrediction = seasonPredictionSupport.hasSeasonPrediction(
                user.getUserId(), competitionDefaults.defaultCompetitionSlug());
        if (!hasSeasonPrediction) return "redirect:/contests";

        model.addAttribute("sprints", contestSupport.resolveSprintOptions());
        model.addAttribute("quarters", contestSupport.resolveQuarterOptions());
        model.addAttribute("pageTitle", "Create a Contest");
        return "contest/create";
    }

    @PostMapping
    public String createContest(
            @RequestParam String name,
            @RequestParam(required = false) Integer maxEntries,
            @RequestParam String fromSprintCode,
            @RequestParam String toSprintCode,
            Model model,
            Principal principal) {

        WebUserDetails user = WebSecurity.resolveUser(principal);
        if (user == null) return "redirect:/auth/login";

        UUID userId = user.getUserId();
        var cmd = new CreatePrivateContestCommand(
                userId, name, maxEntries, fromSprintCode, toSprintCode, competitionDefaults.defaultCompetitionSlug());

        return createPrivateContestUseCase
                .execute(cmd)
                .fold(
                        error -> {
                            model.addAttribute("error", toErrorMessage(error));
                            model.addAttribute("name", name);
                            model.addAttribute("maxEntries", maxEntries);
                            model.addAttribute("fromSprintCode", fromSprintCode);
                            model.addAttribute("toSprintCode", toSprintCode);
                            model.addAttribute("sprints", contestSupport.resolveSprintOptions());
                            model.addAttribute("quarters", contestSupport.resolveQuarterOptions());
                            model.addAttribute("pageTitle", "Create a Contest");
                            return "contest/create";
                        },
                        success -> "redirect:/contests/" + success.contestId());
    }

    private static String toErrorMessage(CreatePrivateContestError error) {
        return switch (error) {
            case CreatePrivateContestError.CompetitionNotFound e -> "Competition not found: " + e.slug();
            case CreatePrivateContestError.SeasonNotFound ignored -> "No active season found.";
            case CreatePrivateContestError.CurrentRoundNotFound ignored -> "Could not determine current round.";
            case CreatePrivateContestError.NoPrediction
            ignored -> "Submit your initial round prediction before creating a contest.";
            case CreatePrivateContestError.InvalidFromSprint e -> "The selected start sprint (" + e.sprintCode()
                    + ") has already ended or is locked.";
            case CreatePrivateContestError.InvalidToCombination e -> "Invalid contest window: " + e.fromCode() + " → "
                    + e.toCode()
                    + ". End it on the start sprint, or on the last sprint of that quarter or a later one.";
            case CreatePrivateContestError.MaxContestsReached e -> "You've reached the limit of " + e.max()
                    + " private contests.";
        };
    }
}
