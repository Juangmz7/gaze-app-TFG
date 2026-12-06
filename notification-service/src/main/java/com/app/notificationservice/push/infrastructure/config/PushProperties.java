package com.app.notificationservice.push.infrastructure.config;

import java.time.Duration;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Push delivery pipeline. {@code enabled} selects the {@code PushNotificationSender} when the context
 * starts (Firebase Cloud Messaging or the disabled sender), so it can be switched with an environment
 * variable in the native image too; FCM's own keys are {@code notifications.push.fcm.*}. The dispatcher delays and the
 * retention cron / locks are read by the {@code @Scheduled}/{@code @SchedulerLock} annotations through
 * placeholders; they are bound here too so a malformed value fails at startup.
 */
@Data
@Validated
@ConfigurationProperties(prefix = "notifications.push")
public class PushProperties {

    /** true: Firebase Cloud Messaging (credentials required); false: every delivery is closed as SKIPPED. */
    private boolean enabled = false;

    /** How long the provider keeps trying to reach an offline device. */
    @NotNull
    private Duration ttl = Duration.ofHours(24);

    @Valid
    @NotNull
    private Dispatcher dispatcher = new Dispatcher();

    @Valid
    @NotNull
    private Retention retention = new Retention();

    @Valid
    @NotNull
    private Grouping grouping = new Grouping();

    @AssertTrue(message = "notifications.push.ttl must be positive")
    public boolean isTtlPositive() {
        return ttl != null && ttl.isPositive();
    }

    @Data
    public static class Dispatcher {

        /** Delay between runs of the scheduled (recovery) dispatcher. */
        @Min(100)
        private long fixedDelayMs = 10_000;

        /** Delay before its first run after startup. */
        @Min(0)
        private long initialDelayMs = 10_000;

        /** Deliveries claimed per run (and per notification on the immediate path). */
        @Min(1)
        @Max(1000)
        private int batchSize = 100;

        /** Attempts before a retryable failure becomes FAILED. */
        @Min(1)
        @Max(100)
        private int maxAttempts = 5;

        /** A PROCESSING delivery whose claim is older than this is reclaimed (its dispatcher died). */
        @NotNull
        private Duration lockTimeout = Duration.ofSeconds(60);

        /** Back-off after the first retryable failure, doubled after each one up to {@code maxBackoff}. */
        @NotNull
        private Duration initialBackoff = Duration.ofSeconds(30);

        @NotNull
        private Duration maxBackoff = Duration.ofMinutes(30);

        @AssertTrue(message = "notifications.push.dispatcher.lock-timeout must be positive")
        public boolean isLockTimeoutPositive() {
            return lockTimeout != null && lockTimeout.isPositive();
        }

        @AssertTrue(message = "notifications.push.dispatcher back-off must be positive and max >= initial")
        public boolean isBackoffValid() {
            return initialBackoff != null && maxBackoff != null && initialBackoff.isPositive()
                    && maxBackoff.compareTo(initialBackoff) >= 0;
        }
    }

    @Data
    public static class Retention {

        /** Spring cron of the retention job; daily at 03:30 by default. {@code "-"} disables it. */
        @NotBlank
        private String cron = "0 30 3 * * *";

        /** SENT / FAILED / SKIPPED deliveries older than this are deleted. */
        @NotNull
        private Duration period = Duration.ofDays(7);

        /** Longest a run may hold the lock if its instance dies; keep it shorter than the interval. */
        @NotNull
        private Duration lockAtMostFor = Duration.ofMinutes(55);

        /** Shortest a run holds the lock, so a slightly late clock does not run the same interval twice. */
        @NotNull
        private Duration lockAtLeastFor = Duration.ofMinutes(5);

        /** Rows deleted per statement. */
        @Min(1)
        @Max(10_000)
        private int batchSize = 1000;

        /** Statements per run, bounding the work of a single run. */
        @Min(1)
        private int maxBatchesPerRun = 50;

        @AssertTrue(message = "notifications.push.retention.period must be positive")
        public boolean isPeriodPositive() {
            return period != null && period.isPositive();
        }
    }

    /** Debounce of the pushes of one inbox item (leading edge, then one trailing push per burst). */
    @Data
    public static class Grouping {

        /** Every new activity of an item with a pending push moves that push back by this much. */
        @NotNull
        private Duration quietPeriod = Duration.ofSeconds(30);

        /** A pending push is never moved beyond this long after the first activity it coalesces. */
        @NotNull
        private Duration maxWait = Duration.ofMinutes(2);

        /** Shortest time between two pushes of the same item. */
        @NotNull
        private Duration cooldown = Duration.ofMinutes(1);

        @AssertTrue(message = "notifications.push.grouping quiet-period and max-wait must be positive, "
                + "quiet-period <= max-wait, and cooldown must not be negative")
        public boolean isValid() {
            return quietPeriod != null && maxWait != null && cooldown != null && quietPeriod.isPositive()
                    && maxWait.isPositive() && quietPeriod.compareTo(maxWait) <= 0 && !cooldown.isNegative();
        }
    }
}
