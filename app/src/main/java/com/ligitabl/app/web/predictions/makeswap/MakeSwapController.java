package com.ligitabl.app.web.predictions.makeswap;

import java.security.Principal;
import java.util.Map;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import com.ligitabl.app.auth.security.WebUserDetails;
import com.ligitabl.app.shared.Either;
import com.ligitabl.app.usecase.prediction.makeswap.MakeSwapUseCase;
import com.ligitabl.app.usecase.prediction.makeswap.SwapCommand;
import com.ligitabl.app.usecase.prediction.makeswap.SwapError;
import com.ligitabl.app.usecase.prediction.makeswap.SwapResult;
import com.ligitabl.app.web.shared.security.WebSecurity;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Controller("webMakeSwapController")
@Slf4j
@RequiredArgsConstructor
@RequestMapping("/seasonprediction")
public class MakeSwapController {
    private final MakeSwapUseCase makeSwapUseCase;

    @PostMapping("/swap")
    @ResponseBody
    public Map<String, Object> swapTeams(
            @RequestBody MakeSwapRequest request, Principal principal, HttpServletResponse response) {
        WebUserDetails userDetails = WebSecurity.resolveUser(principal);
        if (userDetails == null) {
            response.setStatus(401);
            return Map.of("success", false, "message", "Authentication required");
        }

        log.info(
                "POST /seasonprediction/swap - user: {}, teamA: {}, teamB: {}",
                userDetails.getEmail(),
                request.teamACode(),
                request.teamBCode());

        SwapCommand command = new SwapCommand(request.teamACode(), request.teamBCode());

        Either<SwapError, SwapResult> result = makeSwapUseCase.execute(userDetails.getUserId(), command);

        return result.fold(
                error -> {
                    response.setStatus(toHttpStatus(error));
                    log.warn("Swap failed: {}", error);
                    return Map.of("success", false, "message", errorMessage(error));
                },
                updated -> {
                    log.info("Swapped teams successfully");
                    return Map.of("success", true, "message", "Prediction updated successfully");
                });
    }

    public int toHttpStatus(SwapError error) {
        return switch (error) {
            case SwapError.NoPredictionFound __ -> 404;
            case SwapError.RoundNotFound __ -> 404;
            case SwapError.RoundNotOpen __ -> 409;
            case SwapError.CooldownActive __ -> 429;
            case SwapError.MissingTeamCode __ -> 400;
            case SwapError.SameTeam __ -> 400;
            case SwapError.InvalidTeamCode __ -> 400;
            case SwapError.TeamsNotFound __ -> 400;
            case SwapError.SeasonCompleted __ -> 409;
            case SwapError.SeasonNotFound __ -> 404;
            case SwapError.SeasonNotInPlay __ -> 409;
            case SwapError.SeasonInSetupMode __ -> 409;
            case SwapError.UseOpeningWindowFirst __ -> 409;
            case SwapError.PreSeasonOver __ -> 500;
            case SwapError.OpeningAlreadyUsed __ -> 500;
            case SwapError.UseSetupFirst __ -> 409;
            case SwapError.BatchSizeInvalid __ -> 500;
        };
    }

    private String errorMessage(SwapError error) {
        return switch (error) {
            case SwapError.NoPredictionFound __ -> "No prediction found for current season";
            case SwapError.RoundNotFound e -> "Round " + e.roundPosition() + " not found";
            case SwapError.RoundNotOpen e -> "Cannot swap when round is " + e.roundStatus();
            case SwapError.CooldownActive e -> String.format("Next swap available in %.1fh", e.hoursRemaining());
            case SwapError.MissingTeamCode __ -> "Choose two teams to swap";
            case SwapError.SameTeam __ -> "You must swap two different teams";
            case SwapError.InvalidTeamCode e -> "Invalid team code: " + e.code();
            case SwapError.TeamsNotFound e -> "Teams not found in your prediction: " + e.teamACode() + ", "
                    + e.teamBCode();
            case SwapError.SeasonCompleted __ -> "Cannot swap in completed season";
            case SwapError.SeasonNotFound __ -> "No active season found";
            case SwapError.SeasonNotInPlay __ -> "Cannot swap when the season is not in play";
            case SwapError.SeasonInSetupMode __ -> "Season is being reconfigured. Please try again shortly.";
            case SwapError.UseOpeningWindowFirst e -> "Use your opening swaps for round " + e.round() + " first";
            case SwapError.UseSetupFirst __ -> "Save your one-time setup before swapping";
            case SwapError.OpeningAlreadyUsed __ -> "Something went wrong";
            case SwapError.PreSeasonOver __ -> "Something went wrong";
            case SwapError.BatchSizeInvalid __ -> "Something went wrong";
        };
    }
}
