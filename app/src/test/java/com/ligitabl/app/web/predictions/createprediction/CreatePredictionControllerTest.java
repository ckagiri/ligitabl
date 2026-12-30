package com.ligitabl.app.web.predictions.createprediction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import com.ligitabl.app.auth.security.WebUserDetails;
import com.ligitabl.app.shared.Either;
import com.ligitabl.app.usecase.prediction.createprediction.CreatePredictionCommand;
import com.ligitabl.app.usecase.prediction.createprediction.CreatePredictionResult;
import com.ligitabl.app.usecase.prediction.createprediction.CreatePredictionUseCase;

class CreatePredictionControllerTest {

    private final CreatePredictionUseCase useCase = mock(CreatePredictionUseCase.class);
    private final CreatePredictionController controller = new CreatePredictionController(useCase);

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "/contests/join?code=AB%20C1", "/my-table?round=3#top"})
    void sendsThePlayerOnToAPageOfThisSite(String next) {
        assertThat(save(next)).containsEntry("success", true).containsEntry("nextUrl", next);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
            strings = {
                " ",
                "contests",
                "https://other.example",
                "//other.example",
                "/\\other.example",
                "/\t/other.example",
                "/\n/other.example",
                " //other.example",
                "javascript:void(0)"
            })
    void savesButIgnoresAnythingElse(String next) {
        assertThat(save(next)).containsEntry("success", true).doesNotContainKey("nextUrl");
    }

    private Map<String, Object> save(String next) {
        UUID userId = UUID.randomUUID();
        WebUserDetails user = mock(WebUserDetails.class);
        when(user.getUserId()).thenReturn(userId);
        when(useCase.execute(eq(userId), any(CreatePredictionCommand.class)))
                .thenReturn(Either.right(new CreatePredictionResult(UUID.randomUUID(), UUID.randomUUID(), 1, "")));
        var signedIn = new UsernamePasswordAuthenticationToken(user, null, List.of());
        SecurityContextHolder.getContext().setAuthentication(signedIn);
        return controller.createSeasonPrediction(
                new CreatePredictionRequest(List.of()), next, signedIn, new MockHttpServletResponse());
    }
}
