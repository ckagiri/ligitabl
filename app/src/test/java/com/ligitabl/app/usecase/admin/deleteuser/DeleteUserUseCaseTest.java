package com.ligitabl.app.usecase.admin.deleteuser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.ligitabl.model.domain.identity.Email;
import com.ligitabl.model.domain.identity.PublicId;
import com.ligitabl.model.domain.identity.Role;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.repo.ContestRepo;
import com.ligitabl.model.repo.EmailVerificationTokenRepo;
import com.ligitabl.model.repo.EntryRepo;
import com.ligitabl.model.repo.FinalTablePredictionRepo;
import com.ligitabl.model.repo.PasswordResetTokenRepo;
import com.ligitabl.model.repo.RoundResultRepo;
import com.ligitabl.model.repo.RoundSubmissionRepo;
import com.ligitabl.model.repo.SeasonPredictionRepo;
import com.ligitabl.model.repo.UserRepo;
import com.ligitabl.model.repo.WhatIfPredictionRepo;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DeleteUserUseCaseTest {

    @Mock
    UserRepo userRepo;

    @Mock
    SeasonPredictionRepo seasonPredictionRepo;

    @Mock
    EntryRepo entryRepo;

    @Mock
    RoundResultRepo roundResultRepo;

    @Mock
    RoundSubmissionRepo roundSubmissionRepo;

    @Mock
    PasswordResetTokenRepo passwordResetTokenRepo;

    @Mock
    ContestRepo contestRepo;

    @Mock
    WhatIfPredictionRepo whatIfPredictionRepo;

    @Mock
    EmailVerificationTokenRepo emailVerificationTokenRepo;

    @Mock
    FinalTablePredictionRepo finalTablePredictionRepo;

    DeleteUserUseCase useCase;

    UUID userId;
    UUID seasonId;

    @BeforeEach
    void setUp() {
        useCase = new DeleteUserUseCase(
                userRepo,
                seasonPredictionRepo,
                entryRepo,
                roundResultRepo,
                roundSubmissionRepo,
                passwordResetTokenRepo,
                contestRepo,
                whatIfPredictionRepo,
                emailVerificationTokenRepo,
                finalTablePredictionRepo);

        userId = UUID.randomUUID();
        seasonId = UUID.randomUUID();

        User user = User.builder()
                .id(userId)
                .publicId(PublicId.create("AbCd3fGh9J"))
                .email(Email.create("test@example.com"))
                .displayName("Test User")
                .roles(Set.of(Role.PLAYER))
                .emailVerified(true)
                .build();

        when(userRepo.findById(userId)).thenReturn(Optional.of(user));
        when(seasonPredictionRepo.countByUserIds(any())).thenReturn(Map.of(userId, 1));
        when(seasonPredictionRepo.existsByUserAndSeason(userId, seasonId)).thenReturn(true);
        when(seasonPredictionRepo.sumSwapCountsByUserIdsAndSeason(any(), any())).thenReturn(Map.of());
        when(seasonPredictionRepo.findActedUserIds(any(), any())).thenReturn(Set.of());
        when(contestRepo.existsByOwnerId(userId)).thenReturn(false);
    }

    /** Only t_user_role cascades from t_user, so every other child table with an FK must be cleared here. */
    @Test
    void deletesEveryChildTableBeforeTheUser() {
        Object result = useCase.execute(userId, seasonId);

        assertThat(result).isInstanceOf(DeleteUserResult.Ok.class);

        InOrder inOrder = inOrder(
                entryRepo,
                passwordResetTokenRepo,
                emailVerificationTokenRepo,
                finalTablePredictionRepo,
                roundResultRepo,
                roundSubmissionRepo,
                whatIfPredictionRepo,
                seasonPredictionRepo,
                userRepo);

        inOrder.verify(entryRepo).deleteByUserId(userId);
        inOrder.verify(passwordResetTokenRepo).deleteAllForUser(userId);
        inOrder.verify(emailVerificationTokenRepo).deleteAllForUser(userId);
        inOrder.verify(finalTablePredictionRepo).deleteByUserId(userId);
        inOrder.verify(roundResultRepo).deleteByUserId(userId);
        inOrder.verify(roundSubmissionRepo).deleteByUserId(userId);
        inOrder.verify(whatIfPredictionRepo).deleteByUserId(userId);
        inOrder.verify(seasonPredictionRepo).deleteByUserId(userId);
        inOrder.verify(userRepo).delete(userId);
    }

    @Test
    void deletesNothing_whenUserNotFound() {
        UUID unknown = UUID.randomUUID();
        when(userRepo.findById(unknown)).thenReturn(Optional.empty());

        Object result = useCase.execute(unknown, seasonId);

        assertThat(result).isInstanceOf(DeleteUserResult.UserNotFound.class);
        verifyNoChildDeletes();
    }

    @Test
    void deletesNothing_whenUserHasPastSeasonPredictions() {
        when(seasonPredictionRepo.countByUserIds(any())).thenReturn(Map.of(userId, 3));

        Object result = useCase.execute(userId, seasonId);

        assertThat(result).isInstanceOf(DeleteUserResult.NotEligible.class);
        verifyNoChildDeletes();
    }

    @Test
    void deletesNothing_whenUserHasCurrentSeasonSwaps() {
        when(seasonPredictionRepo.sumSwapCountsByUserIdsAndSeason(any(), any())).thenReturn(Map.of(userId, 2));

        Object result = useCase.execute(userId, seasonId);

        assertThat(result).isInstanceOf(DeleteUserResult.NotEligible.class);
        verifyNoChildDeletes();
    }

    @Test
    void deletesNothing_whenUserChangedTheirTableWithoutARecordedSwap() {
        when(seasonPredictionRepo.findActedUserIds(any(), any())).thenReturn(Set.of(userId));

        Object result = useCase.execute(userId, seasonId);

        assertThat(result).isEqualTo(new DeleteUserResult.NotEligible(userId, 0, 0, true));
        verifyNoChildDeletes();
    }

    @Test
    void deletesNothing_whenUserOwnsAContest() {
        when(contestRepo.existsByOwnerId(userId)).thenReturn(true);

        Object result = useCase.execute(userId, seasonId);

        assertThat(result).isInstanceOf(DeleteUserResult.OwnsContest.class);
        verifyNoChildDeletes();
    }

    private void verifyNoChildDeletes() {
        verify(userRepo, never()).delete(any());
        verify(entryRepo, never()).deleteByUserId(any());
        verify(emailVerificationTokenRepo, never()).deleteAllForUser(any());
        verify(finalTablePredictionRepo, never()).deleteByUserId(any());
    }
}
