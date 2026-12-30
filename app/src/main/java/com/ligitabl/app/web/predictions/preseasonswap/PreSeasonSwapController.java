package com.ligitabl.app.web.predictions.preseasonswap;

import java.security.Principal;
import java.util.Map;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import com.ligitabl.app.auth.security.WebUserDetails;
import com.ligitabl.app.usecase.prediction.makeswap.SwapCommand;
import com.ligitabl.app.usecase.prediction.makeswap.SwapError;
import com.ligitabl.app.usecase.prediction.preseasonswap.PreSeasonSwapUseCase;
import com.ligitabl.app.web.predictions.makeswap.MakeSwapRequest;
import com.ligitabl.app.web.shared.security.WebSecurity;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Controller
@Slf4j
@RequiredArgsConstructor
@RequestMapping("/seasonprediction")
public class PreSeasonSwapController {

    private final PreSeasonSwapUseCase preSeasonSwapUseCase;

    @PostMapping("/preseason-swap")
    @ResponseBody
    public Map<String, Object> swapTeams(
            @RequestBody MakeSwapRequest request, Principal principal, HttpServletResponse response) {
        WebUserDetails userDetails = WebSecurity.resolveUser(principal);
        if (userDetails == null) {
            response.setStatus(401);
            return Map.of("success", false, "message", "Authentication required");
        }

        return preSeasonSwapUseCase
                .execute(userDetails.getUserId(), new SwapCommand(request.teamACode(), request.teamBCode()))
                .fold(
                        error -> {
                            response.setStatus(toHttpStatus(error));
                            log.warn("Pre-season swap failed: {}", error);
                            return Map.of("success", false, "message", errorMessage(error));
                        },
                        prediction -> {
                            log.info("[PRE_SEASON_SWAP_SAVED] predictionId={}", prediction.getId());
                            return Map.of("success", true, "message", "Prediction updated successfully");
                        });
    }

    private int toHttpStatus(SwapError error) {
        return switch (error) {
            case SwapError.NoPredictionFound __ -> 404;
            case SwapError.SeasonNotFound __ -> 404;
            case SwapError.CooldownActive __ -> 429;
            case SwapError.UseSetupFirst __ -> 409;
            case SwapError.PreSeasonOver __ -> 409;
            case SwapError.SeasonNotInPlay __ -> 409;
            case SwapError.SeasonCompleted __ -> 409;
            case SwapError.SeasonInSetupMode __ -> 409;
            case SwapError.MissingTeamCode __ -> 400;
            case SwapError.SameTeam __ -> 400;
            case SwapError.InvalidTeamCode __ -> 400;
            case SwapError.TeamsNotFound __ -> 400;
            case SwapError.RoundNotFound __ -> 500;
            case SwapError.RoundNotOpen __ -> 500;
            case SwapError.UseOpeningWindowFirst __ -> 500;
            case SwapError.OpeningAlreadyUsed __ -> 500;
            case SwapError.BatchSizeInvalid __ -> 500;
        };
    }

    private String errorMessage(SwapError error) {
        return switch (error) {
            case SwapError.NoPredictionFound __ -> "No prediction found for current season";
            case SwapError.SeasonNotFound __ -> "No active season found";
            case SwapError.CooldownActive e -> String.format("Next swap available in %.1fh", e.hoursRemaining());
            case SwapError.UseSetupFirst __ -> "Save your one-time setup before swapping";
            case SwapError.PreSeasonOver __ -> "Pre-season is over. Reload the page to make your opening swaps.";
            case SwapError.SeasonNotInPlay __ -> "Cannot swap when the season is not in pre-season";
            case SwapError.SeasonCompleted __ -> "Cannot swap in completed season";
            case SwapError.SeasonInSetupMode __ -> "Season is being reconfigured. Please try again shortly.";
            case SwapError.MissingTeamCode __ -> "Choose two teams to swap";
            case SwapError.SameTeam __ -> "You must swap two different teams";
            case SwapError.InvalidTeamCode e -> "Invalid team code: " + e.code();
            case SwapError.TeamsNotFound e -> "Teams not found in your prediction: " + e.teamACode() + ", "
                    + e.teamBCode();
            case SwapError.RoundNotFound __ -> "Something went wrong";
            case SwapError.RoundNotOpen __ -> "Something went wrong";
            case SwapError.UseOpeningWindowFirst __ -> "Something went wrong";
            case SwapError.OpeningAlreadyUsed __ -> "Something went wrong";
            case SwapError.BatchSizeInvalid __ -> "Something went wrong";
        };
    }
}
