package com.app.notificationservice.push.infrastructure.disabled;

import lombok.extern.slf4j.Slf4j;

import com.app.notificationservice.push.application.port.PushMessage;
import com.app.notificationservice.push.application.port.PushNotificationSender;
import com.app.notificationservice.push.application.port.PushSendResult;

/**
 * The sender while push is switched off ({@code notifications.push.enabled=false}, the default; chosen at
 * startup by {@code PushConfig}): nothing leaves the service and each delivery is closed as SKIPPED, which
 * the retention job removes. Deliveries are not kept for later: a push about an old notification is noise.
 */
@Slf4j
public class DisabledPushNotificationSender implements PushNotificationSender {

    static final String REASON = "push disabled";

    @Override
    public PushSendResult send(PushMessage message) {
        log.debug("Push disabled (notifications.push.enabled=false): not sending to a {} device", message.platform());
        return PushSendResult.skipped(REASON);
    }
}
