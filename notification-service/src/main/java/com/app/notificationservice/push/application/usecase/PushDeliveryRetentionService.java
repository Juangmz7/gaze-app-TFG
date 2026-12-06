package com.app.notificationservice.push.application.usecase;

import java.time.Clock;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.app.notificationservice.push.application.policy.PushRetentionPolicy;
import com.app.notificationservice.push.application.repository.PushDeliveryRepository;

/**
 * Deletes finished (SENT, FAILED, SKIPPED) deliveries older than {@code notifications.push.retention.period}
 * in set-based batches; unfinished ones are never touched. ShedLock makes a single instance run each
 * interval; work per run is bounded by {@code batch-size * max-batches-per-run}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PushDeliveryRetentionService {

    static final String LOCK_NAME = "pushDeliveryRetentionJob";

    private final PushDeliveryRepository pushDeliveryRepository;
    private final PushRetentionPolicy pushRetentionPolicy;
    private final Clock clock;

    @Scheduled(cron = "${notifications.push.retention.cron:0 30 3 * * *}")
    @SchedulerLock(
            name = LOCK_NAME,
            lockAtMostFor = "${notifications.push.retention.lock-at-most-for:PT55M}",
            lockAtLeastFor = "${notifications.push.retention.lock-at-least-for:PT5M}")
    public void run() {
        var createdBefore = clock.instant().minus(pushRetentionPolicy.period());

        var batchSize = pushRetentionPolicy.batchSize();

        var deleted = 0;
        for (int batch = 0; batch < pushRetentionPolicy.maxBatchesPerRun(); batch++) {
            var deletedInBatch = pushDeliveryRepository.deleteFinishedBefore(createdBefore, batchSize);
            deleted += deletedInBatch;
            if (deletedInBatch < batchSize) {
                break;
            }
        }

        log.info("Push delivery retention run finished: deleted {} finished deliveries created before {}",
                deleted, createdBefore);
    }
}
