package com.app.notificationservice.push.infrastructure.disabled;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.app.notificationservice.push.application.port.PushMessage;
import com.app.notificationservice.push.application.port.PushNotificationSender;
import com.app.notificationservice.push.application.port.PushSendResult;

/**
 * The sender while no push provider is integrated ({@code notifications.push.enabled=false}, the
 * default): nothing leaves the service and each delivery is closed as SKIPPED, which the retention job
 * removes. Deliveries are not kept for a future provider: a push about an old notification is noise.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "notifications.push", name = "enabled", havingValue = "false", matchIfMissing = true)
public class DisabledPushNotificationSender implements PushNotificationSender {

    static final String REASON = "push disabled";

    @Override
    public PushSendResult send(PushMessage message) {
        log.debug("Push disabled (notifications.push.enabled=false): not sending to a {} device", message.platform());
        return PushSendResult.skipped(REASON);
    }
}
