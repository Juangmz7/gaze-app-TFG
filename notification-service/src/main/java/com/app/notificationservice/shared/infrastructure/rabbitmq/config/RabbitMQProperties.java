package com.app.notificationservice.shared.infrastructure.rabbitmq.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "rabbitmq")
public class RabbitMQProperties {

    private Exchanges exchange = new Exchanges();

    // ---------------------------------------------------------------
    // Exchanges (incoming sources + outgoing target)
    // ---------------------------------------------------------------
    @Data
    public static class Exchanges {
        private UserExchange user = new UserExchange();
        private PostExchange post = new PostExchange();
        private NotificationExchange notification = new NotificationExchange();

        @Data
        public static class UserExchange {
            private String events;        // x.user.events          (incoming source)
        }

        @Data
        public static class PostExchange {
            private String events;        // x.post.events          (incoming source)
        }

        @Data
        public static class NotificationExchange {
            private String events;        // x.notification.events  (outgoing target)
        }
    }
}
