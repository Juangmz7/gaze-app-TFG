package com.app.notificationservice.shared.infrastructure.repository;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.app.notificationservice.TestcontainersConfiguration;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ProcessedEventsRepositoryIT {

    private static final String EVENT_TYPE = "PostLikeCreatedEvent";

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Autowired
    private ProcessedEventsRepository processedEventsRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        processedEventsRepository.deleteAll();
    }

    @Test
    void shouldInsertAnEventOnceAndIgnoreASecondInsertOfTheSameId() {
        var eventId = UUID.randomUUID();
        var correlationId = UUID.randomUUID();

        var firstInsert = processedEventsRepository.insertIfAbsent(eventId, correlationId, EVENT_TYPE);
        var secondInsert = processedEventsRepository.insertIfAbsent(eventId, UUID.randomUUID(), "OtherEvent");

        assertThat(firstInsert).isEqualTo(1);
        assertThat(secondInsert).isZero();
        assertThat(countRowsWithId(eventId)).isEqualTo(1);
        var stored = processedEventsRepository.findById(eventId).orElseThrow();
        assertThat(stored.getCorrelationId()).isEqualTo(correlationId);
        assertThat(stored.getEventType()).isEqualTo(EVENT_TYPE);
        assertThat(stored.getProcessedAt()).isNotNull();
    }

    @Test
    void shouldReportTheEventAsProcessedOnlyAfterItIsInserted() {
        var eventId = UUID.randomUUID();

        assertThat(processedEventsRepository.existsById(eventId)).isFalse();

        processedEventsRepository.insertIfAbsent(eventId, UUID.randomUUID(), EVENT_TYPE);

        assertThat(processedEventsRepository.existsById(eventId)).isTrue();
    }

    @Test
    void shouldAllowMultipleEventsWithTheSameCorrelationId() {
        var correlationId = UUID.randomUUID();

        var firstInsert = processedEventsRepository.insertIfAbsent(UUID.randomUUID(), correlationId, EVENT_TYPE);
        var secondInsert = processedEventsRepository.insertIfAbsent(UUID.randomUUID(), correlationId, EVENT_TYPE);

        assertThat(firstInsert).isEqualTo(1);
        assertThat(secondInsert).isEqualTo(1);
        assertThat(countRowsWithCorrelationId(correlationId)).isEqualTo(2);
    }

    @Test
    void shouldIndexTheCorrelationId() {
        var indexDefinition = jdbcTemplate.queryForObject("""
                SELECT indexdef
                FROM pg_indexes
                WHERE schemaname = current_schema()
                  AND indexname = 'idx_processed_events_correlation_id'
                """, String.class);

        assertThat(indexDefinition).contains("(correlation_id)");
    }

    private int countRowsWithId(UUID eventId) {
        var rowCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_events WHERE id = ?", Integer.class, eventId);
        return rowCount == null ? 0 : rowCount;
    }

    private int countRowsWithCorrelationId(UUID correlationId) {
        var rowCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_events WHERE correlation_id = ?", Integer.class, correlationId);
        return rowCount == null ? 0 : rowCount;
    }
}
