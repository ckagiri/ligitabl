package com.ligitabl.app.scheduling.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.ligitabl.app.scheduling.health.JobHeartbeat;
import com.ligitabl.app.scheduling.health.JobNames;
import com.ligitabl.app.scheduling.health.ScheduledJobRunner;
import com.ligitabl.app.testsupport.TestClock;
import com.ligitabl.app.usecase.notification.joinreminder.EnqueueJoinRemindersUseCase;

@ExtendWith(MockitoExtension.class)
class JoinReminderJobTest {

    @Mock
    EnqueueJoinRemindersUseCase enqueueJoinRemindersUseCase;

    private JobHeartbeat heartbeat;
    private JoinReminderJob job;

    @BeforeEach
    void setUp() {
        heartbeat = new JobHeartbeat(TestClock.FIXED);
        job = new JoinReminderJob(enqueueJoinRemindersUseCase, new ScheduledJobRunner(heartbeat), heartbeat);
        job.registerHeartbeat();
    }

    @Test
    void registersBeforeItsFirstRun() {
        assertThat(entry().pingCount()).isZero();
        assertThat(entry().lastPingAt()).isNull();
    }

    @Test
    void successfulRun_pings() {
        job.run();

        verify(enqueueJoinRemindersUseCase).execute();
        assertThat(entry().pingCount()).isEqualTo(1);
    }

    @Test
    void failedRun_doesNotPingOrEscape() {
        doThrow(new IllegalStateException("db down"))
                .when(enqueueJoinRemindersUseCase)
                .execute();

        job.run();

        assertThat(entry().pingCount()).isZero();
    }

    private JobHeartbeat.Entry entry() {
        assertThat(heartbeat.snapshot())
                .extracting(JobHeartbeat.Entry::jobName)
                .containsExactly(JobNames.JOIN_REMINDER);
        return heartbeat.snapshot().get(0);
    }
}
