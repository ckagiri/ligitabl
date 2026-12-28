package com.ligitabl.app.scheduling.outbox;

import java.time.Duration;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.ligitabl.app.scheduling.health.JobHeartbeat;
import com.ligitabl.app.scheduling.health.JobNames;
import com.ligitabl.app.scheduling.health.ScheduledJobRunner;
import com.ligitabl.app.usecase.notification.joinreminder.EnqueueJoinRemindersUseCase;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "ligitabl.email.join-reminder.enabled", havingValue = "true")
public class JoinReminderJob {

    /** Daily 09:00 cron; with the grace on top, one missed run alerts before the next is due. */
    private static final Duration HEARTBEAT_MAX_INTERVAL = Duration.ofHours(26);

    private final EnqueueJoinRemindersUseCase enqueueJoinRemindersUseCase;
    private final ScheduledJobRunner runner;
    private final JobHeartbeat heartbeat;

    @PostConstruct
    void registerHeartbeat() {
        heartbeat.register(JobNames.JOIN_REMINDER, HEARTBEAT_MAX_INTERVAL);
    }

    @Scheduled(cron = "${ligitabl.email.join-reminder.cron:0 0 9 * * *}")
    public void run() {
        // A day the use case skips still pings: the heartbeat says the cron ran, not that emails went out.
        runner.runSafely(JobNames.JOIN_REMINDER, enqueueJoinRemindersUseCase::execute);
    }
}
