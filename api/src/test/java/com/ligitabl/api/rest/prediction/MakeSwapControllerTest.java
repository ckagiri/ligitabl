package com.ligitabl.api.rest.prediction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpStatus;

import com.ligitabl.api.auth.CurrentUserId;
import com.ligitabl.api.shared.Either;
import com.ligitabl.api.usecase.prediction.makeswap.MakeSwapUseCase;
import com.ligitabl.api.usecase.prediction.makeswap.SwapCommand;
import com.ligitabl.api.usecase.prediction.makeswap.SwapError;

class MakeSwapControllerTest {

    private final MakeSwapUseCase makeSwapUseCase = mock();
    private final CurrentUserId currentUserId = mock();
    private final MakeSwapController controller = new MakeSwapController(makeSwapUseCase, currentUserId);

    static Stream<Arguments> clientErrors() {
        return Stream.of(
                Arguments.of(
                        new SwapError.InvalidTeamCode("XXX"),
                        HttpStatus.BAD_REQUEST,
                        Map.of("error", "INVALID_TEAM_CODE", "message", "Invalid team code: XXX", "team_code", "XXX")),
                Arguments.of(
                        new SwapError.MissingTeamCode(),
                        HttpStatus.BAD_REQUEST,
                        Map.of("error", "MISSING_TEAM_CODE", "message", "Both teamACode and teamBCode are required")),
                Arguments.of(
                        new SwapError.SameTeam(),
                        HttpStatus.BAD_REQUEST,
                        Map.of("error", "SAME_TEAM", "message", "Team A and Team B must be different")),
                Arguments.of(
                        new SwapError.OpeningAlreadyUsed(5),
                        HttpStatus.CONFLICT,
                        Map.of("error", "OPENING_ALREADY_USED", "message", "Opening swaps already used for round 5")),
                Arguments.of(
                        new SwapError.BatchSizeInvalid(3),
                        HttpStatus.BAD_REQUEST,
                        Map.of("error", "BATCH_SIZE_INVALID", "message", "Invalid number of swaps: 3")));
    }

    @ParameterizedTest
    @MethodSource("clientErrors")
    void clientErrorsAreNotServerErrors(SwapError error, HttpStatus status, Map<String, Object> body) {
        UUID userId = UUID.randomUUID();
        SwapCommand command = new SwapCommand("XXX", "ARS");
        when(currentUserId.require()).thenReturn(userId);
        when(makeSwapUseCase.execute(userId, command)).thenReturn(Either.left(error));

        var response = controller.makeSwap(command);

        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody()).isEqualTo(body);
    }
}
