package com.app.notificationservice.shared.infrastructure.rabbitmq.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "rabbitmq")
public class RabbitMQProperties {

    private Queues queue = new Queues();
    private Exchanges exchange = new Exchanges();
    private RoutingKeys rk = new RoutingKeys();

    // ---------------------------------------------------------------
    // Queues (consumed)
    // ---------------------------------------------------------------
    @Data
    public static class Queues {
        private UserQueues user = new UserQueues();
        private String post;              // q.notification-service.post

        @Data
        public static class UserQueues {
            private String fast;          // q.notification-service.user.fast
            private String slow;          // q.notification-service.user.slow
        }
    }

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

    // ---------------------------------------------------------------
    // Routing keys (consumed)
    // ---------------------------------------------------------------
    @Data
    public static class RoutingKeys {
        private UserKeys user = new UserKeys();
        private PostKeys post = new PostKeys();

        @Data
        public static class UserKeys {
            private String registered;    // rk.user.registered
            private String updated;       // rk.user.updated
            private String deleted;       // rk.user.deleted
            private CreatedDeleted follow = new CreatedDeleted();   // rk.user.follow.*
            private CreatedDeleted block = new CreatedDeleted();    // rk.user.block.*
        }

        @Data
        public static class PostKeys {
            private String created;       // rk.post.created
            private String updated;       // rk.post.updated
            private String deleted;       // rk.post.deleted
            private CreatedDeleted like = new CreatedDeleted();     // rk.post.like.*
            private CreatedDeleted share = new CreatedDeleted();    // rk.post.share.*
            private CommentKeys comment = new CommentKeys();
            private CollabKeys collab = new CollabKeys();
        }

        @Data
        public static class CommentKeys {
            private String created;       // rk.post.comment.created
            private String updated;       // rk.post.comment.updated
            private String deleted;       // rk.post.comment.deleted
            private CreatedDeleted like = new CreatedDeleted();     // rk.post.comment.like.*
        }

        @Data
        public static class CollabKeys {
            private CollabOpenedKeys opened = new CollabOpenedKeys();
            private String closed;        // rk.post.collab.closed
            private String deleted;       // rk.post.collab.deleted
            private CollabRequestKeys request = new CollabRequestKeys();
        }

        @Data
        public static class CollabOpenedKeys {
            private String postCreated;   // rk.post.collab.opened.post-created
            private String existingPost;  // rk.post.collab.opened.existing-post
        }

        @Data
        public static class CollabRequestKeys {
            private String created;       // rk.post.collab.request.created
            private String accepted;      // rk.post.collab.request.accepted
            private String declined;      // rk.post.collab.request.declined
            private String deleted;       // rk.post.collab.request.deleted
        }

        @Data
        public static class CreatedDeleted {
            private String created;
            private String deleted;
        }
    }
}
