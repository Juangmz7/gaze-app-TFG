package com.app.notificationservice.shared.infrastructure.outbox;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import com.app.notificationservice.TestcontainersConfiguration;
import com.app.notificationservice.shared.domain.events.OutboxEventCreatedDomainEvent;
import com.app.notificationservice.shared.infrastructure.entity.OutboxEvent;
import com.app.notificationservice.shared.infrastructure.enums.EventStatus;
import com.app.notificationservice.shared.infrastructure.exceptions.EventPublisherNotFound;
import com.app.notificationservice.shared.infrastructure.mapper.JsonMapper;
import com.app.notificationservice.shared.infrastructure.rabbitmq.config.RabbitMQProperties;
import com.app.notificationservice.shared.infrastructure.repository.OutboxEventRepository;
import com.app.notificationservice.shared.testutil.OutboxTestConfiguration;
import com.app.notificationservice.shared.testutil.TestOutboxEvent;
import com.app.notificationservice.shared.testutil.TestOutboxEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, OutboxTestConfiguration.class})
@SpringBootTest(properties = {
        // Keep the scheduler out of the way: each test drives the relay explicitly
        "outbox.relay.fixed-delay-ms=3600000"
})
@ExtendWith(OutputCaptureExtension.class)
class OutboxRelayIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private OutboxRelay outboxRelay;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private AmqpAdmin amqpAdmin;

    @Autowired
    private RabbitMQProperties rabbitMQProperties;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private ApplicationEventPublisher applicationEventPublisher;

    @BeforeEach
    void setUp() {
        amqpAdmin.purgeQueue(OutboxTestConfiguration.TEST_QUEUE, false);
    }

    @AfterEach
    void tearDown() {
        outboxEventRepository.deleteAll();
    }

    @Test
    void shouldStoreTheDestinationOfTheMatchingPublisherAtInsertTime() {
        var outboxId = savePendingTestEvent(UUID.randomUUID());

        var saved = outboxEventRepository.findById(outboxId).orElseThrow();

        assertThat(saved.getExchange()).isEqualTo(rabbitMQProperties.getExchange().getNotification().getEvents());
        assertThat(saved.getRoutingKey()).isEqualTo(TestOutboxEventPublisher.ROUTING_KEY);
        assertThat(saved.getStatus()).isEqualTo(EventStatus.PENDING);
        assertThat(saved.getAttempts()).isZero();
    }

    @Test
    void shouldPublishRightAfterTheBusinessTransactionCommitsAndMarkTheRowProcessed() {
        var correlationId = UUID.randomUUID();
        var outboxId = UUID.randomUUID();
        var event = new TestOutboxEvent(outboxId, correlationId, Instant.now().truncatedTo(ChronoUnit.MICROS), "hello");

        transactionTemplate.executeWithoutResult(status -> {
            outboxEventRepository.save(pendingRow(outboxId, correlationId, jsonMapper.toJson(event)));
            applicationEventPublisher.publishEvent(new OutboxEventCreatedDomainEvent(outboxId));
        });

        var message = rabbitTemplate.receive(OutboxTestConfiguration.TEST_QUEUE, TIMEOUT.toMillis());
        assertThat(message).as("message published to the bound test queue").isNotNull();
        var properties = message.getMessageProperties();
        assertThat(properties.getMessageId()).isEqualTo(outboxId.toString());
        assertThat(properties.getCorrelationId()).isEqualTo(correlationId.toString());
        assertThat(properties.getContentType()).isEqualTo(MessageProperties.CONTENT_TYPE_JSON);
        assertThat(properties.getHeaders())
                .containsEntry(DefaultJacksonJavaTypeMapper.DEFAULT_CLASSID_FIELD_NAME,
                        TestOutboxEvent.class.getSimpleName());
        assertThat(properties.getReceivedRoutingKey()).isEqualTo(TestOutboxEventPublisher.ROUTING_KEY);
        assertThat(jsonMapper.fromJson(new String(message.getBody(), StandardCharsets.UTF_8), TestOutboxEvent.class))
                .isEqualTo(event);

        await().atMost(TIMEOUT).untilAsserted(() -> {
            var processed = outboxEventRepository.findById(outboxId).orElseThrow();
            assertThat(processed.getStatus()).isEqualTo(EventStatus.PROCESSED);
            assertThat(processed.getAttempts()).isEqualTo(1);
            assertThat(processed.getProcessedAt()).isNotNull();
            assertThat(processed.getLockedAt()).isNull();
        });
    }

    @Test
    void shouldNotPublishWhenTheBusinessTransactionRollsBack() {
        var outboxId = UUID.randomUUID();

        transactionTemplate.executeWithoutResult(status -> {
            outboxEventRepository.save(pendingRow(outboxId, UUID.randomUUID(), "{}"));
            applicationEventPublisher.publishEvent(new OutboxEventCreatedDomainEvent(outboxId));
            status.setRollbackOnly();
        });

        assertThat(outboxEventRepository.findById(outboxId)).isEmpty();
        assertThat(rabbitTemplate.receive(OutboxTestConfiguration.TEST_QUEUE, 500)).isNull();
    }

    @Test
    void shouldRecoverAPendingRowThroughTheScheduledRelay() {
        var outboxId = savePendingTestEvent(UUID.randomUUID());

        outboxRelay.relay();

        var processed = outboxEventRepository.findById(outboxId).orElseThrow();
        assertThat(processed.getStatus()).isEqualTo(EventStatus.PROCESSED);
        assertThat(processed.getAttempts()).isEqualTo(1);
        var message = rabbitTemplate.receive(OutboxTestConfiguration.TEST_QUEUE, TIMEOUT.toMillis());
        assertThat(message).isNotNull();
        assertThat(message.getMessageProperties().getMessageId()).isEqualTo(outboxId.toString());
    }

    @Test
    void shouldRejectOutboxRowsWithoutPublisherInsteadOfLeavingThemPending() {
        assertThatThrownBy(() -> outboxEventRepository.save(OutboxEvent.builder()
                .id(UUID.randomUUID())
                .correlationId(UUID.randomUUID())
                .payload("{}")
                .eventType("UnknownEvent")
                .status(EventStatus.PENDING)
                .build()))
                .isInstanceOf(EventPublisherNotFound.class)
                .hasMessage("No publisher for: UnknownEvent");
    }

    @Test
    void shouldKeepEventPendingWhenBrokerRejectsItAndMoveItToFailedAfterMaxAttempts() {
        var outboxId = savePendingTestEvent(UUID.randomUUID());
        jdbcTemplate.update("UPDATE outbox_event SET exchange = 'x.does-not-exist' WHERE id = ?", outboxId);

        outboxRelay.relay();

        var retried = outboxEventRepository.findById(outboxId).orElseThrow();
        assertThat(retried.getStatus()).isEqualTo(EventStatus.PENDING);
        assertThat(retried.getAttempts()).isEqualTo(1);
        assertThat(retried.getLastError()).isNotBlank();
        assertThat(retried.getLockedAt()).isNull();

        jdbcTemplate.update("UPDATE outbox_event SET attempts = ? WHERE id = ?", OutboxRelay.MAX_ATTEMPTS - 1, outboxId);

        outboxRelay.relay();

        var failed = outboxEventRepository.findById(outboxId).orElseThrow();
        assertThat(failed.getStatus()).isEqualTo(EventStatus.FAILED);
        assertThat(failed.getAttempts()).isEqualTo(OutboxRelay.MAX_ATTEMPTS);
    }

    @Test
    void shouldReleaseTheRowAsPendingWhenTheBrokerIsDown() throws IOException {
        var outboxId = savePendingTestEvent(UUID.randomUUID());
        var connectionFactory = unreachableBroker();
        try {
            var relayWithoutBroker = new OutboxRelay(outboxEventRepository, mandatoryTemplate(connectionFactory));

            // The immediate send claims the row before publishing: the attempt counts and is released
            relayWithoutBroker.relayImmediately(outboxId);

            var released = outboxEventRepository.findById(outboxId).orElseThrow();
            assertThat(released.getStatus()).isEqualTo(EventStatus.PENDING);
            assertThat(released.getAttempts()).isEqualTo(1);
            assertThat(released.getLastError()).isNotBlank();

            // The scheduled relay checks the broker first and claims nothing while it is down
            relayWithoutBroker.relay();

            assertThat(outboxEventRepository.findById(outboxId).orElseThrow().getAttempts()).isEqualTo(1);
        } finally {
            connectionFactory.destroy();
        }

        // Once the broker is back the row is delivered
        outboxRelay.relay();

        assertThat(outboxEventRepository.findById(outboxId).orElseThrow().getStatus()).isEqualTo(EventStatus.PROCESSED);
    }

    @Test
    void shouldMarkAnUnroutableEventAsProcessedAndWarn(CapturedOutput output) {
        var outboxId = savePendingTestEvent(UUID.randomUUID());
        jdbcTemplate.update("UPDATE outbox_event SET routing_key = 'rk.notification.unbound' WHERE id = ?", outboxId);

        outboxRelay.relay();

        var processed = outboxEventRepository.findById(outboxId).orElseThrow();
        assertThat(processed.getStatus()).isEqualTo(EventStatus.PROCESSED);
        assertThat(processed.getAttempts()).isEqualTo(1);
        assertThat(output.getOut())
                .contains("WARN")
                .contains("Outbox event was unroutable and is marked as processed: id=" + outboxId);
    }

    @Test
    void shouldReclaimEventWhoseRelayDiedMidPublish() {
        var outboxId = savePendingTestEvent(UUID.randomUUID());
        jdbcTemplate.update(
                "UPDATE outbox_event SET status = 'PROCESSING', attempts = 1, locked_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minus(OutboxRelay.LOCK_TIMEOUT).minusSeconds(1)),
                outboxId
        );

        outboxRelay.relay();

        var processed = outboxEventRepository.findById(outboxId).orElseThrow();
        assertThat(processed.getStatus()).isEqualTo(EventStatus.PROCESSED);
        assertThat(processed.getAttempts()).isEqualTo(2);
    }

    @Test
    void shouldNotReclaimEventWhileItsLockIsStillValid() {
        var outboxId = savePendingTestEvent(UUID.randomUUID());
        jdbcTemplate.update(
                "UPDATE outbox_event SET status = 'PROCESSING', attempts = 1, locked_at = now() WHERE id = ?",
                outboxId
        );

        outboxRelay.relay();
        outboxRelay.relayImmediately(outboxId);

        assertThat(outboxEventRepository.findById(outboxId).orElseThrow().getStatus())
                .isEqualTo(EventStatus.PROCESSING);
    }

    @Test
    void shouldIgnoreAFailureReportedByARelayWhoseClaimExpired() {
        var outboxId = savePendingTestEvent(UUID.randomUUID());
        // Relay A claimed the row (attempt 1) and stalled; relay B reclaimed it (attempt 2)
        jdbcTemplate.update("UPDATE outbox_event SET status = 'PROCESSING', attempts = 2, locked_at = now() WHERE id = ?",
                outboxId);

        // A's late failure must not release the claim B still holds
        assertThat(outboxEventRepository.markFailedAttempt(outboxId, 1, EventStatus.PENDING.name(), "late failure"))
                .isZero();
        var stillClaimed = outboxEventRepository.findById(outboxId).orElseThrow();
        assertThat(stillClaimed.getStatus()).isEqualTo(EventStatus.PROCESSING);
        assertThat(stillClaimed.getLockedAt()).isNotNull();

        // Nor undo B's confirmed publish, whatever attempt it reports
        outboxEventRepository.markProcessed(outboxId);
        assertThat(outboxEventRepository.markFailedAttempt(outboxId, 2, EventStatus.FAILED.name(), "late failure"))
                .isZero();
        assertThat(outboxEventRepository.findById(outboxId).orElseThrow().getStatus()).isEqualTo(EventStatus.PROCESSED);
    }

    @Test
    void shouldDeleteOnlyOldProcessedEvents() {
        var oldProcessed = savePendingTestEvent(UUID.randomUUID());
        var recentProcessed = savePendingTestEvent(UUID.randomUUID());
        var pending = savePendingTestEvent(UUID.randomUUID());
        jdbcTemplate.update("UPDATE outbox_event SET status = 'PROCESSED', processed_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minus(OutboxRelay.PROCESSED_RETENTION).minusSeconds(60)), oldProcessed);
        jdbcTemplate.update("UPDATE outbox_event SET status = 'PROCESSED', processed_at = now() WHERE id = ?",
                recentProcessed);

        outboxRelay.deleteProcessed();

        assertThat(outboxEventRepository.findById(oldProcessed)).isEmpty();
        assertThat(outboxEventRepository.findById(recentProcessed)).isPresent();
        assertThat(outboxEventRepository.findById(pending)).isPresent();
    }

    private UUID savePendingTestEvent(UUID correlationId) {
        var outboxId = UUID.randomUUID();
        var event = new TestOutboxEvent(outboxId, correlationId, Instant.now().truncatedTo(ChronoUnit.MICROS), "test");
        outboxEventRepository.save(pendingRow(outboxId, correlationId, jsonMapper.toJson(event)));
        return outboxId;
    }

    private static OutboxEvent pendingRow(UUID outboxId, UUID correlationId, String payload) {
        return OutboxEvent.builder()
                .id(outboxId)
                .correlationId(correlationId)
                .payload(payload)
                .eventType(TestOutboxEvent.class.getSimpleName())
                .status(EventStatus.PENDING)
                .build();
    }

    /** A connection factory configured like the application's, pointing at a port nothing listens on. */
    private static CachingConnectionFactory unreachableBroker() throws IOException {
        int closedPort;
        try (var socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        var connectionFactory = new CachingConnectionFactory("localhost", closedPort);
        connectionFactory.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
        connectionFactory.setPublisherReturns(true);
        connectionFactory.setConnectionTimeout(1000);
        return connectionFactory;
    }

    private static RabbitTemplate mandatoryTemplate(CachingConnectionFactory connectionFactory) {
        var template = new RabbitTemplate(connectionFactory);
        template.setMandatory(true);
        return template;
    }
}
