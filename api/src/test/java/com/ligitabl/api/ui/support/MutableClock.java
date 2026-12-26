package com.ligitabl.api.ui.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import com.ligitabl.api.testsupport.TestCalendar;

/**
 * The app's {@code Clock}, moved by the test. It drives season phase, round locking and cooldowns.
 * Login sessions stay on system time, so moving it never logs anyone out.
 */
public class MutableClock extends Clock {

    private final AtomicReference<Instant> now = new AtomicReference<>(TestCalendar.MID_SEASON);

    public void advance(Duration by) {
        now.updateAndGet(instant -> instant.plus(by));
    }

    public void reset() {
        now.set(TestCalendar.MID_SEASON);
    }

    @Override
    public Instant instant() {
        return now.get();
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    /** Every reader is on UTC; a second zone would need a view that shares this instant. */
    @Override
    public Clock withZone(ZoneId zone) {
        if (ZoneOffset.UTC.equals(zone.normalized())) {
            return this;
        }
        throw new UnsupportedOperationException("MutableClock is UTC only");
    }
}
