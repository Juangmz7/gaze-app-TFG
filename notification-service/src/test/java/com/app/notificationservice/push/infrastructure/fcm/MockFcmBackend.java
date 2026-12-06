package com.app.notificationservice.push.infrastructure.fcm;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import com.google.api.client.http.LowLevelHttpRequest;
import com.google.api.client.http.LowLevelHttpResponse;
import com.google.api.client.testing.http.MockHttpTransport;
import com.google.api.client.testing.http.MockLowLevelHttpRequest;
import com.google.api.client.testing.http.MockLowLevelHttpResponse;
import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseOptions;

/**
 * FCM's HTTP API played by google-http-client's {@link MockHttpTransport}: the real Firebase Admin SDK
 * (FirebaseMessaging, its JSON writer, error parsing) runs against canned answers, with an in-memory access
 * token instead of a service-account key. Nothing leaves the JVM.
 */
final class MockFcmBackend {

    static final String PROJECT_ID = "test-project";
    static final String ACCESS_TOKEN = "test-access-token";
    static final String MESSAGE_ID = "projects/test-project/messages/0:1700000000000000%abc";
    static final String SEND_URL = "https://fcm.googleapis.com/v1/projects/test-project/messages:send";
    private static final String FCM_ERROR_TYPE = "type.googleapis.com/google.firebase.fcm.v1.FcmError";
    /** The google.rpc status FCM puts next to each HTTP status. */
    private static final Map<Integer, String> GOOGLE_RPC_STATUS = Map.of(
            400, "INVALID_ARGUMENT", 401, "UNAUTHENTICATED", 403, "PERMISSION_DENIED", 404, "NOT_FOUND",
            429, "RESOURCE_EXHAUSTED", 500, "INTERNAL", 503, "UNAVAILABLE");

    private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();
    private volatile Answer answer = Answer.status(200, String.format("{\"name\": \"%s\"}", MESSAGE_ID));

    /** Answers every request with this FCM error (the code goes in the FcmError detail). */
    MockFcmBackend failWith(int httpStatus, String fcmErrorCode) {
        answer = Answer.status(httpStatus, String.format("""
                {"error": {"code": %d, "message": "Request failed", "status": "%s",
                 "details": [{"@type": "%s", "errorCode": "%s"}]}}
                """, httpStatus, GOOGLE_RPC_STATUS.getOrDefault(httpStatus, "UNKNOWN"), FCM_ERROR_TYPE, fcmErrorCode));
        return this;
    }

    /** Answers with an HTTP error that has no FCM detail. */
    MockFcmBackend failWithStatus(int httpStatus) {
        answer = Answer.status(httpStatus, "{\"error\": {\"message\": \"Request failed\"}}");
        return this;
    }

    /** The transport throws instead of answering (connect / read timeout, reset). */
    MockFcmBackend failWithIo(IOException exception) {
        answer = Answer.io(Objects.requireNonNull(exception));
        return this;
    }

    FirebaseOptions options(FcmProperties properties) {
        return FirebaseOptionsFactory.options(properties, credentials())
                .setHttpTransport(new RecordingTransport())
                .build();
    }

    FirebaseMessagingGateway gateway() {
        var properties = new FcmProperties();
        properties.setProjectId(PROJECT_ID);
        return gateway(properties);
    }

    FirebaseMessagingGateway gateway(FcmProperties properties) {
        return new FirebaseMessagingGateway(options(properties));
    }

    List<RecordedRequest> requests() {
        return List.copyOf(requests);
    }

    /** An in-memory access token; "refreshing" it (the SDK does on a 401) hands out the same kind of token. */
    static GoogleCredentials credentials() {
        return new TestCredentials();
    }

    private static AccessToken accessToken() {
        return new AccessToken(ACCESS_TOKEN, Date.from(Instant.now().plus(Duration.ofHours(1))));
    }

    private static final class TestCredentials extends GoogleCredentials {

        private TestCredentials() {
            super(GoogleCredentials.newBuilder().setAccessToken(accessToken()));
        }

        @Override
        public AccessToken refreshAccessToken() {
            return accessToken();
        }
    }

    record RecordedRequest(String method, String url, String authorization, String body, int connectTimeout,
                           int readTimeout, int writeTimeout) {
    }

    private record Answer(int status, String body, IOException failure) {

        static Answer status(int status, String body) {
            return new Answer(status, body, null);
        }

        static Answer io(IOException failure) {
            return new Answer(0, null, failure);
        }
    }

    private final class RecordingTransport extends MockHttpTransport {

        @Override
        public LowLevelHttpRequest buildRequest(String method, String url) {
            return new RecordingRequest(method, url);
        }
    }

    private final class RecordingRequest extends MockLowLevelHttpRequest {

        private final String method;
        private int connectTimeout;
        private int readTimeout;
        private int writeTimeout;

        private RecordingRequest(String method, String url) {
            super(url);
            this.method = method;
        }

        @Override
        public void setTimeout(int connectTimeout, int readTimeout) {
            this.connectTimeout = connectTimeout;
            this.readTimeout = readTimeout;
        }

        @Override
        public void setWriteTimeout(int writeTimeout) {
            this.writeTimeout = writeTimeout;
        }

        @Override
        public LowLevelHttpResponse execute() throws IOException {
            requests.add(new RecordedRequest(method, getUrl(), getFirstHeaderValue("Authorization"),
                    getContentAsString(), connectTimeout, readTimeout, writeTimeout));
            var current = answer;
            if (current.failure() != null) {
                throw current.failure();
            }
            return new MockLowLevelHttpResponse()
                    .setStatusCode(current.status())
                    .setContentType("application/json; charset=UTF-8")
                    .setContent(current.body());
        }
    }
}
