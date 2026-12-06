package com.app.notificationservice.push.domain.enums;

/**
 * PENDING -> PROCESSING (claimed) -> SENT | PENDING again (retry) | FAILED | SKIPPED. SENT, FAILED and
 * SKIPPED are final and removed by the retention job.
 */
public enum PushDeliveryStatus {
    PENDING,
    PROCESSING,
    SENT,
    FAILED,
    SKIPPED
}
