package com.app.notificationservice.shared.infrastructure.schema;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.orm.jpa.JpaVendorAdapter;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.hibernate.SpringBeanContainer;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import com.app.notificationservice.shared.infrastructure.outbox.OutboxDestinationResolver;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
class NotificationProductionSchemaValidationIT {

    private static final String SCHEMA = "db/schema/notification-service-prod.sql";

    @Container
    static PostgreSQLContainer POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:latest"));

    @BeforeEach
    void resetSchema() {
        execute("DROP SCHEMA IF EXISTS public CASCADE");
        execute("CREATE SCHEMA public");
    }

    @Test
    void shouldCreateTheWholeSchemaOnAnEmptyDatabaseAndStayIdempotent() {
        applySchemaPatch(SCHEMA);
        assertThatNoException().isThrownBy(() -> bootstrapSchema("validate"));

        // Re-running it (every deployment does) must be a no-op
        applySchemaPatch(SCHEMA);
        assertThatNoException().isThrownBy(() -> bootstrapSchema("validate"));
    }

    @Test
    void shouldCreateTheIndexesTheRelayAndTheListenersRelyOn() {
        applySchemaPatch(SCHEMA);

        assertThat(indexDefinition("processed_events", "idx_processed_events_correlation_id"))
                .contains("(correlation_id)");
        assertThat(indexDefinition("outbox_event", "idx_outbox_event_unfinished"))
                .contains("(created_at)", "WHERE", "'PENDING'", "'PROCESSING'");
    }

    @Test
    void shouldCreateTheNotificationKeysAndIndexesTheInboxAndTheCleanupsRelyOn() {
        applySchemaPatch(SCHEMA);

        assertThat(indexDefinition("notifications", "uk_notifications_source_event_recipient"))
                .contains("UNIQUE", "(source_event_id, recipient_id)");
        assertThat(indexDefinition("notifications", "uk_notifications_recipient_dedup_key"))
                .contains("UNIQUE", "(recipient_id, dedup_key)");
        assertThat(indexDefinition("notifications", "idx_notifications_recipient_created_at_id"))
                .contains("(recipient_id, created_at DESC, id DESC)");
        assertThat(indexDefinition("notifications", "idx_notifications_recipient_unread"))
                .contains("(recipient_id)", "WHERE (read_at IS NULL)");
        assertThat(indexDefinition("notifications", "idx_notifications_post_id")).contains("(post_id)");
        assertThat(indexDefinition("notifications", "idx_notifications_comment_id")).contains("(comment_id)");
        assertThat(indexDefinition("notifications", "idx_notifications_collab_id")).contains("(collab_id)");
        assertThat(indexDefinition("notifications", "idx_notifications_actor_id")).contains("(actor_id)");
        assertThat(indexDefinition("comments", "idx_comments_reply_to")).contains("(reply_to)");
        assertThat(indexDefinition("blocks", "pk_blocks")).contains("(blocker_id, blocked_id)");
    }

    @Test
    void shouldCreateTheDeviceAndPushDeliveryKeysAndIndexesTheDispatchersRelyOn() {
        applySchemaPatch(SCHEMA);

        assertThat(indexDefinition("user_devices", "uk_user_devices_token")).contains("UNIQUE", "(token)");
        assertThat(indexDefinition("user_devices", "idx_user_devices_user_id")).contains("(user_id)");
        assertThat(indexDefinition("push_deliveries", "uk_push_deliveries_notification_device"))
                .contains("UNIQUE", "(notification_id, device_id)");
        assertThat(indexDefinition("push_deliveries", "idx_push_deliveries_unfinished"))
                .contains("(next_attempt_at)", "WHERE", "'PENDING'", "'PROCESSING'");
        assertThat(indexDefinition("push_deliveries", "idx_push_deliveries_created_at")).contains("(created_at)");
    }

    @Test
    void shouldNotDeclareForeignKeysTowardsTheReadModels() {
        applySchemaPatch(SCHEMA);

        assertThat(foreignKeyCount()).isZero();
    }

    @Test
    void shouldRecreateAMissingTableBeforeProductionValidationPasses() {
        applySchemaPatch(SCHEMA);
        execute("DROP TABLE shedlock");

        assertThatThrownBy(() -> bootstrapSchema("validate"))
                .hasRootCauseInstanceOf(Exception.class)
                .hasMessageContaining("shedlock");

        applySchemaPatch(SCHEMA);

        assertThatNoException().isThrownBy(() -> bootstrapSchema("validate"));
    }

    @Test
    void shouldMatchTheTablesHibernateCreatesFromTheEntities() {
        bootstrapSchema("create");

        // The file only adds what is missing: on a schema built from the entities it changes nothing
        applySchemaPatch(SCHEMA);

        assertThatNoException().isThrownBy(() -> bootstrapSchema("validate"));
    }

    private String indexDefinition(String tableName, String indexName) {
        try (Connection connection = connect();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT indexdef FROM pg_indexes WHERE tablename = '%s' AND indexname = '%s'"
                             .formatted(tableName, indexName))) {
            assertThat(resultSet.next()).as("index %s on %s", indexName, tableName).isTrue();
            return resultSet.getString("indexdef");
        } catch (java.sql.SQLException exception) {
            throw new IllegalStateException("Failed to inspect index " + indexName, exception);
        }
    }

    private int foreignKeyCount() {
        try (Connection connection = connect();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT COUNT(*) FROM information_schema.table_constraints "
                             + "WHERE constraint_type = 'FOREIGN KEY'")) {
            resultSet.next();
            return resultSet.getInt(1);
        } catch (java.sql.SQLException exception) {
            throw new IllegalStateException("Failed to count foreign keys", exception);
        }
    }

    /*
     * Runs the whole script in one simple-query call, as psql would. Splitting it on ';'
     * (ResourceDatabasePopulator) breaks the DO $$ ... $$ blocks migrations may use.
     */
    private void applySchemaPatch(String resourcePath) {
        try {
            execute(new ClassPathResource(resourcePath).getContentAsString(StandardCharsets.UTF_8));
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Failed to read " + resourcePath, exception);
        }
    }

    private void execute(String sql) {
        try (Connection connection = connect();
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to execute SQL: " + sql, exception);
        }
    }

    private static Connection connect() throws java.sql.SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private void bootstrapSchema(String ddlAuto) {
        LocalContainerEntityManagerFactoryBean entityManagerFactory = new LocalContainerEntityManagerFactoryBean();
        entityManagerFactory.setDataSource(dataSource());
        entityManagerFactory.setPackagesToScan("com.app.notificationservice");
        entityManagerFactory.setJpaVendorAdapter(jpaVendorAdapter());
        entityManagerFactory.setJpaPropertyMap(Map.of(
                "hibernate.hbm2ddl.auto", ddlAuto,
                "hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect",
                "hibernate.resource.beans.container", entityListenerBeans(),
                // Same naming as Spring Boot in production (snake_case columns), so the
                // validated mapping is the one prod validates
                "hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy",
                "hibernate.implicit_naming_strategy", "org.springframework.boot.hibernate.SpringImplicitNamingStrategy"
        ));

        try {
            entityManagerFactory.afterPropertiesSet();
            var emf = entityManagerFactory.getObject();
            if (emf != null) {
                emf.close();
            }
        } finally {
            entityManagerFactory.destroy();
        }
    }

    /*
     * Without Spring, Hibernate cannot build entity listeners that take constructor
     * arguments (OutboxDestinationResolver needs the publishers). Schema bootstrap and
     * validation never fire them, so an instance with no publishers is enough.
     */
    private static SpringBeanContainer entityListenerBeans() {
        var beanFactory = new DefaultListableBeanFactory();
        beanFactory.registerSingleton("outboxDestinationResolver", new OutboxDestinationResolver(List.of()));
        return new SpringBeanContainer(beanFactory);
    }

    private DataSource dataSource() {
        HikariConfig config = new HikariConfig();
        config.setDriverClassName(org.postgresql.Driver.class.getName());
        config.setJdbcUrl(POSTGRES.getJdbcUrl());
        config.setUsername(POSTGRES.getUsername());
        config.setPassword(POSTGRES.getPassword());
        config.setMaximumPoolSize(1);
        config.setMinimumIdle(1);
        config.setAutoCommit(false);
        return new HikariDataSource(config);
    }

    private JpaVendorAdapter jpaVendorAdapter() {
        HibernateJpaVendorAdapter adapter = new HibernateJpaVendorAdapter();
        adapter.setShowSql(false);
        adapter.setGenerateDdl(false);
        adapter.setDatabasePlatform("org.hibernate.dialect.PostgreSQLDialect");
        return adapter;
    }
}
