package com.app.notificationservice.push.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PushGroupingPolicyTest {

    private static final Duration QUIET_PERIOD = Duration.ofSeconds(30);
    private static final Duration MAX_WAIT = Duration.ofMinutes(2);
    private static final Duration COOLDOWN = Duration.ofMinutes(1);
    private static final Instant T0 = Instant.parse("2026-12-03T10:00:00Z");

    private final PushGroupingPolicy policy = new PushGroupingPolicy(QUIET_PERIOD, MAX_WAIT, COOLDOWN);

    @Test
    void shouldPushTheFirstActivityOfAnItemAtOnce() {
        var schedule = policy.schedule(new PushGroupState(true, null, false, null), T0);

        assertThat(schedule).isEqualTo(new PushSchedule(T0, T0, true));
    }

    @Test
    void shouldPushAtOnceWhenTheLastPushIsOlderThanTheCooldownAndNothingIsPending() {
        var lastPushedAt = T0.minus(COOLDOWN);

        var schedule = policy.schedule(new PushGroupState(true, lastPushedAt, false, null), T0);

        assertThat(schedule).isEqualTo(PushSchedule.now(T0));
    }

    @Test
    void shouldCoalesceActivityWithinTheCooldownIntoATrailingPushDueWhenTheCooldownEnds() {
        var lastPushedAt = T0.minusSeconds(5);

        var schedule = policy.schedule(new PushGroupState(true, lastPushedAt, false, null), T0);

        assertThat(schedule).isEqualTo(PushSchedule.trailing(T0, lastPushedAt.plus(COOLDOWN)));
    }

    @Test
    void shouldDueTheTrailingPushAQuietPeriodAfterTheLatestActivityOnceTheCooldownIsOver() {
        var lastPushedAt = T0.minus(Duration.ofMinutes(10));
        var pendingSince = T0.minusSeconds(20);

        var schedule = policy.schedule(new PushGroupState(true, lastPushedAt, false, pendingSince), T0);

        assertThat(schedule).isEqualTo(PushSchedule.trailing(pendingSince, T0.plus(QUIET_PERIOD)));
    }

    @Test
    void shouldMoveThePendingPushBackByTheQuietPeriodOnEveryNewActivity() {
        var pendingSince = T0;
        var state = new PushGroupState(true, null, false, pendingSince);

        var first = policy.schedule(state, T0.plusSeconds(10));
        var second = policy.schedule(state, T0.plusSeconds(25));

        assertThat(first.dueAt()).isEqualTo(T0.plusSeconds(40));
        assertThat(second.dueAt()).isEqualTo(T0.plusSeconds(55));
        assertThat(second.firstPendingAt()).isEqualTo(pendingSince);
    }

    @Test
    void shouldNeverMoveThePendingPushBeyondMaxWaitAfterTheFirstPendingActivity() {
        var pendingSince = T0;

        var schedule = policy.schedule(new PushGroupState(true, null, false, pendingSince), T0.plusSeconds(110));

        assertThat(schedule.dueAt()).isEqualTo(T0.plus(MAX_WAIT));
    }

    @Test
    void shouldCoalesceActivityThatArrivesWhileAPushOfTheItemIsInFlight() {
        var schedule = policy.schedule(new PushGroupState(true, null, true, null), T0);

        assertThat(schedule).isEqualTo(PushSchedule.trailing(T0, T0.plus(QUIET_PERIOD)));
    }

    @Test
    void shouldKeepTheCooldownEvenWhenTheMaxWaitCapIsEarlier() {
        var lastPushedAt = T0.minusSeconds(10);
        var pendingSince = T0.minus(MAX_WAIT);

        var schedule = policy.schedule(new PushGroupState(true, lastPushedAt, false, pendingSince), T0);

        assertThat(schedule.dueAt()).isEqualTo(lastPushedAt.plus(COOLDOWN));
    }

    @Test
    void shouldPushNeverGroupedTypesAtOnceWhateverTheState() {
        var busy = new PushGroupState(false, T0.minusSeconds(1), true, T0.minusSeconds(5));

        var schedule = policy.schedule(busy, T0);

        assertThat(schedule).isEqualTo(PushSchedule.now(T0));
    }

    @Test
    void shouldSendTwoPushesForABurstOfFiveLikesWithinTenSeconds() {
        var pushes = simulate(List.of(T0, T0.plusSeconds(2), T0.plusSeconds(5), T0.plusSeconds(7),
                T0.plusSeconds(10)), T0.plus(Duration.ofMinutes(10)));

        assertThat(pushes).containsExactly(T0, T0.plus(COOLDOWN));
    }

    @Test
    void shouldSendOnePushForASingleActivity() {
        var pushes = simulate(List.of(T0), T0.plus(Duration.ofMinutes(10)));

        assertThat(pushes).containsExactly(T0);
    }

    @Test
    void shouldPushAContinuousStreamAboutEveryMaxWaitNeitherOncePerActivityNorNever() {
        var activities = new ArrayList<Instant>();
        for (int second = 0; second < 600; second += 10) {
            activities.add(T0.plusSeconds(second));
        }

        var pushes = simulate(activities, T0.plus(Duration.ofMinutes(15)));

        assertThat(pushes).hasSizeBetween(5, 7);
        for (int i = 1; i < pushes.size(); i++) {
            var gap = Duration.between(pushes.get(i - 1), pushes.get(i));
            assertThat(gap).isGreaterThanOrEqualTo(COOLDOWN)
                    .isLessThanOrEqualTo(MAX_WAIT.plusSeconds(10));
        }
    }

    @Test
    void shouldRejectAQuietPeriodLongerThanTheMaxWait() {
        assertThatThrownBy(() -> new PushGroupingPolicy(Duration.ofMinutes(3), MAX_WAIT, COOLDOWN))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectNullOrNonPositiveDurations() {
        assertThatThrownBy(() -> new PushGroupingPolicy(null, MAX_WAIT, COOLDOWN))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PushGroupingPolicy(Duration.ZERO, MAX_WAIT, COOLDOWN))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PushGroupingPolicy(QUIET_PERIOD, MAX_WAIT, Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldAcceptAZeroCooldown() {
        var noCooldown = new PushGroupingPolicy(QUIET_PERIOD, MAX_WAIT, Duration.ZERO);

        assertThat(noCooldown.schedule(new PushGroupState(true, T0, false, null), T0)).isEqualTo(PushSchedule.now(T0));
    }

    /**
     * One item and one device: each activity is scheduled with the policy (a pending push keeps its due time
     * when it is already due, as the upsert does), and a dispatcher sends whatever is due every second.
     * Returns when each push was sent.
     */
    private List<Instant> simulate(List<Instant> activities, Instant end) {
        var pushes = new ArrayList<Instant>();
        Instant lastPushedAt = null;
        Instant pendingSince = null;
        Instant dueAt = null;
        var next = 0;
        for (var now = T0; !now.isAfter(end); now = now.plusSeconds(1)) {
            while (next < activities.size() && !activities.get(next).isAfter(now)) {
                var schedule = policy.schedule(new PushGroupState(true, lastPushedAt, false, pendingSince), now);
                var alreadyDue = dueAt != null && !dueAt.isAfter(now);
                dueAt = alreadyDue ? dueAt : schedule.dueAt();
                pendingSince = pendingSince != null ? pendingSince : schedule.firstPendingAt();
                next++;
            }
            if (dueAt != null && !dueAt.isAfter(now)) {
                pushes.add(now);
                lastPushedAt = now;
                pendingSince = null;
                dueAt = null;
            }
        }
        return pushes;
    }
}
