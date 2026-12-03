package com.app.notificationservice.shared.infrastructure.rabbitmq.config;

import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Exchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;

import static org.assertj.core.api.Assertions.assertThat;

class RabbitMQConfigTest {

    private final RabbitMQConfig config = new RabbitMQConfig(properties());

    @Test
    void shouldDeclareThePropertyDrivenTopicExchangesWithTheirDeadLetterExchanges() {
        var declarables = config.notificationServiceSchema().getDeclarables();
        Map<String, Exchange> exchanges = declarables.stream()
                .filter(Exchange.class::isInstance)
                .map(Exchange.class::cast)
                .collect(Collectors.toMap(Exchange::getName, exchange -> exchange));

        assertThat(exchanges).containsOnlyKeys(
                "x.user.events", "x.user.events.dlx",
                "x.post.events", "x.post.events.dlx",
                "x.notification.events", "x.notification.events.dlx");
        assertThat(exchanges.get("x.user.events")).isInstanceOf(TopicExchange.class);
        assertThat(exchanges.get("x.post.events")).isInstanceOf(TopicExchange.class);
        assertThat(exchanges.get("x.notification.events")).isInstanceOf(TopicExchange.class);
        assertThat(exchanges.get("x.notification.events.dlx")).isInstanceOf(DirectExchange.class);
        assertThat(exchanges.values()).allSatisfy(exchange -> assertThat(exchange.isDurable()).isTrue());
    }

    @Test
    void shouldNotDeclareQueuesOrBindingsBeforeTheirListenersExist() {
        var declarables = config.notificationServiceSchema().getDeclarables();

        assertThat(declarables).noneMatch(Queue.class::isInstance);
        assertThat(declarables).noneMatch(Binding.class::isInstance);
    }

    @Test
    void shouldBuildDurableQueuesThatDeadLetterToTheExchangeDlxWithTheQueueFallBackKey() {
        var queue = config.buildQueue("q.notification-service.post", "x.post.events");
        var dlq = config.buildDlq("q.notification-service.post");

        assertThat(queue.isDurable()).isTrue();
        assertThat(queue.getArguments())
                .containsEntry("x-dead-letter-exchange", "x.post.events.dlx")
                .containsEntry("x-dead-letter-routing-key", "q.notification-service.post.fall-back");
        assertThat(dlq.getName()).isEqualTo("q.notification-service.post.dlq");
        assertThat(dlq.isDurable()).isTrue();
    }

    @Test
    void shouldConvertMessagesWithJackson() {
        assertThat(config.messageConverter()).isInstanceOf(JacksonJsonMessageConverter.class);
    }

    private static RabbitMQProperties properties() {
        var properties = new RabbitMQProperties();
        properties.getExchange().getUser().setEvents("x.user.events");
        properties.getExchange().getPost().setEvents("x.post.events");
        properties.getExchange().getNotification().setEvents("x.notification.events");
        return properties;
    }
}
