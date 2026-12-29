package com.ligitabl.app.web.leaderboard;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.security.Principal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.ligitabl.app.auth.impersonation.ImpersonationContext;
import com.ligitabl.app.auth.impersonation.UserSummary;
import com.ligitabl.app.auth.security.WebUserDetails;
import com.ligitabl.app.shared.Either;
import com.ligitabl.app.usecase.leaderboard.getleaderboard.GetLeaderboardQuery;
import com.ligitabl.app.usecase.leaderboard.getleaderboard.GetLeaderboardResult;
import com.ligitabl.app.usecase.leaderboard.getleaderboard.GetLeaderboardUseCase;
import com.ligitabl.model.domain.identity.Role;
import com.ligitabl.model.domain.league.CompetitionPhaseFixtures;
import com.ligitabl.model.domain.league.PhaseRules;
import com.ligitabl.model.domain.league.PhaseType;
import com.ligitabl.model.domain.league.RoundSpan;
import com.ligitabl.model.query.LeaderboardEntry;

import jakarta.servlet.http.HttpServletResponse;

/**
 * The leaderboard's "your row" must follow the effective user: while an admin impersonates a
 * player, the highlighted row and the pinned footer describe the player, not the admin.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("GetLeaderboardController — current user follows impersonation")
class GetLeaderboardControllerTest {

    @Mock
    private GetLeaderboardUseCase getLeaderboardUseCase;

    @Mock
    private HttpServletResponse response;

    private GetLeaderboardController controller;

    private final Model model = new ExtendedModelMap();
    private final Principal principal = () -> "admin@example.com";

    private final UserSummary admin = new UserSummary(
            UUID.randomUUID(), "admin-public-id", "admin@example.com", "Admin User", Set.of(Role.ADMIN));
    private final UserSummary target = new UserSummary(
            UUID.randomUUID(), "target-public-id", "player@example.com", "Target Player", Set.of(Role.PLAYER));

    @BeforeEach
    void setUp() {
        controller = new GetLeaderboardController(getLeaderboardUseCase);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("while impersonating, the query carries the impersonated user's id")
    void usesImpersonatedUserId() {
        authenticateAs(admin);
        impersonate(admin, target);
        stubUseCase();

        controller.getLeaderboard(null, 1, null, principal, model, response, null);

        assertEquals(target.id(), capturedQuery().userId());
    }

    @Test
    @DisplayName("while impersonating, the pinned footer name is the impersonated user's")
    void usesImpersonatedDisplayName() {
        authenticateAs(admin);
        impersonate(admin, target);
        stubUseCase();

        controller.getLeaderboard(null, 1, null, principal, model, response, null);

        assertEquals("Target Player", model.getAttribute("currentUserName"));
    }

    @Test
    @DisplayName("without impersonation, the query carries the logged-in user's own id")
    void usesOwnUserIdWhenNotImpersonating() {
        authenticateAs(admin);
        bindRequest(ImpersonationContext.notImpersonating(admin));
        stubUseCase();

        controller.getLeaderboard(null, 1, null, principal, model, response, null);

        assertEquals(admin.id(), capturedQuery().userId());
        assertEquals("Admin User", model.getAttribute("currentUserName"));
    }

    @Test
    @DisplayName("an anonymous request has no current user")
    void anonymousHasNoCurrentUser() {
        stubUseCase();

        controller.getLeaderboard(null, 1, null, null, model, response, null);

        assertNull(capturedQuery().userId());
        assertNull(model.getAttribute("currentUserName"));
    }

    @Test
    @DisplayName("the group cookie becomes the query's preferred type")
    void passesPreferredGroupFromCookie() {
        stubUseCase();

        controller.getLeaderboard(null, 1, "QUARTER", null, model, response, null);

        assertEquals(PhaseType.QUARTER, capturedQuery().preferredType());
    }

    @Test
    @DisplayName("an unrecognised group cookie is ignored")
    void ignoresUnrecognisedGroupCookie() {
        stubUseCase();

        controller.getLeaderboard(null, 1, "quarters", null, model, response, null);

        assertNull(capturedQuery().preferredType());
    }

    @Test
    @DisplayName("the HALF cookie becomes the query's preferred type")
    void passesPreferredHalfFromCookie() {
        stubUseCase();

        controller.getLeaderboard(null, 1, "HALF", null, model, response, null);

        assertEquals(PhaseType.HALF, capturedQuery().preferredType());
    }

    @Test
    @DisplayName("the model names each group's current phase and where the next one starts")
    void modelHasCurrentAndNextPhases() {
        List<RoundSpan> quartersAndSprints = CompetitionPhaseFixtures.phases();
        List<RoundSpan> halves = PhaseRules.halvesOf(quartersAndSprints);
        stubUseCase(emptyResult()
                .phases(Stream.concat(quartersAndSprints.stream(), halves.stream())
                        .toList())
                .currentSprint(CompetitionPhaseFixtures.s("S4"))
                .currentQuarter(CompetitionPhaseFixtures.s("Q2"))
                .currentHalf(halves.get(0)));

        controller.getLeaderboard(null, 1, null, null, model, response, null);

        assertEquals("S4", model.getAttribute("currentSprint"));
        assertEquals("Q2", model.getAttribute("currentQuarter"));
        assertEquals("H1", model.getAttribute("currentHalf"));
        assertEquals(20, model.getAttribute("nextSprintFrom"));
        assertEquals(20, model.getAttribute("nextQuarterFrom"));
        assertEquals(20, model.getAttribute("nextHalfFrom"));
    }

    @Test
    @DisplayName("no current half and nothing after the last sprint: those attributes are null")
    void modelWithoutHalvesOrNextSprint() {
        stubUseCase(emptyResult()
                .phases(CompetitionPhaseFixtures.phases())
                .currentSprint(CompetitionPhaseFixtures.s("S8")));

        controller.getLeaderboard(null, 1, null, null, model, response, null);

        assertNull(model.getAttribute("currentHalf"));
        assertNull(model.getAttribute("nextHalfFrom"));
        assertNull(model.getAttribute("nextSprintFrom"));
    }

    private GetLeaderboardQuery capturedQuery() {
        ArgumentCaptor<GetLeaderboardQuery> captor = ArgumentCaptor.forClass(GetLeaderboardQuery.class);
        verify(getLeaderboardUseCase).execute(captor.capture());
        return captor.getValue();
    }

    private void stubUseCase() {
        stubUseCase(emptyResult());
    }

    private void stubUseCase(GetLeaderboardResult.GetLeaderboardResultBuilder result) {
        when(getLeaderboardUseCase.execute(any())).thenReturn(Either.right(result.build()));
    }

    private static GetLeaderboardResult.GetLeaderboardResultBuilder emptyResult() {
        RoundSpan phase = RoundSpan.builder()
                .code("overall")
                .name("Overall")
                .from(1)
                .to(38)
                .type(PhaseType.FULL_SEASON)
                .build();
        return GetLeaderboardResult.builder()
                .contestId(UUID.randomUUID())
                .phase(phase)
                .currentSprint(null)
                .currentQuarter(null)
                .effectiveToRound(1)
                .rankings(List.<LeaderboardEntry>of())
                .phases(List.of(phase))
                .userEntry(null)
                .userInCurrentPage(false)
                .userPageOffset(0)
                .totalParticipants(0)
                .hasNext(false)
                .hasPrevious(false)
                .offset(0)
                .limit(10);
    }

    private void authenticateAs(UserSummary user) {
        WebUserDetails details = new WebUserDetails(
                user.id(),
                user.publicId(),
                user.email(),
                user.displayName(),
                null,
                user.roles().stream()
                        .map(role -> new SimpleGrantedAuthority("ROLE_" + role.name()))
                        .toList());
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities()));
    }

    private void impersonate(UserSummary original, UserSummary effective) {
        bindRequest(ImpersonationContext.impersonating(original, effective));
    }

    /** Mirrors {@code ImpersonationSessionFilter}: the context lives on the request. */
    private void bindRequest(ImpersonationContext context) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(ImpersonationContext.REQUEST_ATTRIBUTE, context);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }
}
