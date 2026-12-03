package com.app.notificationservice.shared.infrastructure.security;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.databind.json.JsonMapper;

import com.app.notificationservice.device.domain.exception.InvalidDeviceTokenException;
import com.app.notificationservice.notification.domain.exception.InvalidNotificationFilterException;
import com.app.notificationservice.notification.domain.exception.InvalidNotificationIdsException;
import com.app.notificationservice.notification.domain.exception.NotificationNotFoundException;
import com.app.notificationservice.shared.domain.exception.DomainException;
import com.app.notificationservice.shared.domain.exception.InvalidCursorException;
import com.app.notificationservice.shared.domain.exception.InvalidPageLimitException;
import com.app.notificationservice.shared.infrastructure.entity.OutboxEvent;

import static org.assertj.core.api.Assertions.assertThat;

class ApiExceptionHandlerTest {

    private static final String PATH = "/api/notifications";

    private final ApiExceptionHandler apiExceptionHandler = new ApiExceptionHandler();

    @Test
    void shouldMapADomainExceptionSubclassToBadRequestWithItsMessage() {
        var response = apiExceptionHandler.handleDomainException(
                new TestDomainException("Notification limit must be positive"), request());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(response.getBody().getError()).isEqualTo(HttpStatus.BAD_REQUEST.getReasonPhrase());
        assertThat(response.getBody().getErrorCode()).isEqualTo(ApiErrorCode.BAD_REQUEST);
        assertThat(response.getBody().getMessage()).isEqualTo("Notification limit must be positive");
        assertThat(response.getBody().getPath()).isEqualTo(PATH);
        assertThat(response.getBody().getTimestamp()).isNotNull();
    }

    @Test
    void shouldMapAnUnexpectedExceptionToInternalErrorWithoutLeakingItsMessage() {
        var response = apiExceptionHandler.handleException(
                new IllegalStateException("could not execute statement [ERROR: duplicate key value violates "
                        + "unique constraint \"pk_outbox_event\"]"), request());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getErrorCode()).isEqualTo(ApiErrorCode.INTERNAL_ERROR);
        assertThat(response.getBody().getMessage())
                .isEqualTo("An unexpected error occurred")
                .doesNotContain("pk_outbox_event", "duplicate key");
    }

    @Test
    void shouldMapUnreadableBodyToBadRequestWithoutLeakingParserDetails() {
        var exception = new HttpMessageNotReadableException(
                "Cannot deserialize value of type NotificationType", new MockHttpInputMessage(new byte[0]));

        var response = apiExceptionHandler.handleHttpMessageNotReadableException(exception, request());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getErrorCode()).isEqualTo(ApiErrorCode.VALIDATION_ERROR);
        assertThat(response.getBody().getMessage()).doesNotContain("NotificationType");
    }

    @Test
    void shouldMapObjectOptimisticLockingFailureExceptionToHttpConflict() {
        var exception = new ObjectOptimisticLockingFailureException(OutboxEvent.class, UUID.randomUUID());

        var response = apiExceptionHandler.handleOptimisticLockingFailureException(exception, request());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().getErrorCode()).isEqualTo(ApiErrorCode.CONFLICT);
        assertThat(response.getBody().getMessage()).doesNotContain(OutboxEvent.class.getName());
    }

    @Test
    void shouldMapAnUnknownPathToNotFound() {
        var response = apiExceptionHandler.handleNoResourceFoundException(
                new NoResourceFoundException(HttpMethod.GET, PATH, PATH), request());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody().getErrorCode()).isEqualTo(ApiErrorCode.NOT_FOUND);
        assertThat(response.getBody().getMessage()).isEqualTo("Resource not found");
    }

    @Test
    void shouldMapIllegalArgumentToBadRequest() {
        var response = apiExceptionHandler.handleBadRequestException(
                new IllegalArgumentException("limit must be a number"), request());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getErrorCode()).isEqualTo(ApiErrorCode.BAD_REQUEST);
    }

    @Test
    void shouldSerializeGenericErrorCodesByName() {
        var json = JsonMapper.builder().build();

        assertThat(json.writeValueAsString(ApiErrorCode.NOT_FOUND)).isEqualTo("\"NOT_FOUND\"");
        assertThat(json.writeValueAsString(ApiErrorCode.INVALID_JWT)).isEqualTo("\"INVALID_JWT\"");
    }

    @Test
    void shouldMapAnInvalidDeviceTokenToBadRequestWithItsFeatureCode() {
        var response = apiExceptionHandler.handleInvalidDeviceTokenException(
                new InvalidDeviceTokenException("Device token must not be blank"), request());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getErrorCode()).isEqualTo(ApiErrorCode.INVALID_DEVICE_TOKEN);
        assertThat(response.getBody().getMessage()).isEqualTo("Device token must not be blank");
    }

    @Test
    void shouldSerializeFeatureErrorCodesInSnakeCase() {
        var json = JsonMapper.builder().build();

        assertThat(json.writeValueAsString(ApiErrorCode.INVALID_DEVICE_TOKEN)).isEqualTo("\"invalid_device_token\"");
        assertThat(json.writeValueAsString(ApiErrorCode.INVALID_CURSOR)).isEqualTo("\"invalid_cursor\"");
        assertThat(json.writeValueAsString(ApiErrorCode.INVALID_LIMIT)).isEqualTo("\"invalid_limit\"");
        assertThat(json.writeValueAsString(ApiErrorCode.INVALID_FILTER)).isEqualTo("\"invalid_filter\"");
        assertThat(json.writeValueAsString(ApiErrorCode.NOTIFICATION_NOT_FOUND))
                .isEqualTo("\"notification_not_found\"");
        assertThat(json.writeValueAsString(ApiErrorCode.INVALID_NOTIFICATION_IDS))
                .isEqualTo("\"invalid_notification_ids\"");
    }

    @Test
    void shouldMapInvalidPagingAndFilterValuesToBadRequestWithTheirFeatureCodes() {
        var cursor = apiExceptionHandler.handleInvalidCursorException(
                new InvalidCursorException("cursor is malformed"), request());
        var limit = apiExceptionHandler.handleInvalidPageLimitException(
                new InvalidPageLimitException("limit must be a whole number from 1 to 50"), request());
        var filter = apiExceptionHandler.handleInvalidNotificationFilterException(
                new InvalidNotificationFilterException("filter must be one of all, likes"), request());

        assertThat(cursor.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(cursor.getBody().getErrorCode()).isEqualTo(ApiErrorCode.INVALID_CURSOR);
        assertThat(limit.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(limit.getBody().getErrorCode()).isEqualTo(ApiErrorCode.INVALID_LIMIT);
        assertThat(filter.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(filter.getBody().getErrorCode()).isEqualTo(ApiErrorCode.INVALID_FILTER);
    }

    @Test
    void shouldMapAMissingNotificationToNotFoundNeverForbidden() {
        var notificationId = UUID.randomUUID();

        var response = apiExceptionHandler.handleNotificationNotFoundException(
                new NotificationNotFoundException(notificationId), request());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody().getErrorCode()).isEqualTo(ApiErrorCode.NOTIFICATION_NOT_FOUND);
        assertThat(response.getBody().getMessage()).contains(notificationId.toString());
    }

    @Test
    void shouldMapInvalidNotificationIdsToBadRequestWithTheirFeatureCode() {
        var response = apiExceptionHandler.handleInvalidNotificationIdsException(
                new InvalidNotificationIdsException("ids must hold from 1 to 100 notification ids"), request());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getErrorCode()).isEqualTo(ApiErrorCode.INVALID_NOTIFICATION_IDS);
        assertThat(response.getBody().getMessage()).isEqualTo("ids must hold from 1 to 100 notification ids");
    }

    private static MockHttpServletRequest request() {
        var request = new MockHttpServletRequest();
        request.setRequestURI(PATH);
        return request;
    }

    private static final class TestDomainException extends DomainException {
        private TestDomainException(String message) {
            super(message);
        }
    }
}
