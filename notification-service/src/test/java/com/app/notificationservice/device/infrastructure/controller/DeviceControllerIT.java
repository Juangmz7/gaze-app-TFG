package com.app.notificationservice.device.infrastructure.controller;

import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.app.notificationservice.TestcontainersConfiguration;
import com.app.notificationservice.device.domain.enums.DevicePlatform;
import com.app.notificationservice.device.testutil.DeviceTokenMother;
import com.app.notificationservice.shared.infrastructure.mapper.JsonMapper;
import com.app.notificationservice.shared.infrastructure.security.ApiErrorCode;
import com.app.notificationservice.shared.testutil.NotificationIntegrationSeeder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class DeviceControllerIT {

    private static final String PATH = "/api/notifications/devices";
    private static final String INVALID_DEVICE_TOKEN = "invalid_device_token";
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID OTHER_USER_ID = UUID.randomUUID();

    @Autowired
    private WebApplicationContext webApplicationContext;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JsonMapper jsonMapper;

    private MockMvc mockMvc;
    private NotificationIntegrationSeeder seeder;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
        seeder = new NotificationIntegrationSeeder(jdbcTemplate);
        seeder.reset();
    }

    @Test
    void shouldRegisterAnActiveDeviceForTheCallerAndAnswerItsId() throws Exception {
        var token = DeviceTokenMother.token();

        var deviceId = register(USER_ID, token, "IOS");

        assertThat(seeder.row("user_devices", "id", deviceId))
                .containsEntry("user_id", USER_ID)
                .containsEntry("token", token)
                .containsEntry("platform", DevicePlatform.IOS.name())
                .containsEntry("active", true)
                .containsEntry("deactivated_at", null);
    }

    @Test
    void shouldKeepOneDeviceWhenTheSameUserRegistersTheTokenAgain() throws Exception {
        var token = DeviceTokenMother.token();

        var first = register(USER_ID, token, "IOS");
        var second = register(USER_ID, token, "ANDROID");

        assertThat(second).isEqualTo(first);
        assertThat(seeder.count("user_devices")).isEqualTo(1);
        assertThat(seeder.row("user_devices", "id", first))
                .containsEntry("platform", DevicePlatform.ANDROID.name())
                .containsEntry("active", true);
    }

    @Test
    void shouldMoveATokenToTheLastUserThatRegistersIt() throws Exception {
        var token = DeviceTokenMother.token();

        var first = register(USER_ID, token, "ANDROID");
        var second = register(OTHER_USER_ID, token, "ANDROID");

        assertThat(second).isEqualTo(first);
        assertThat(seeder.count("user_devices")).isEqualTo(1);
        assertThat(seeder.row("user_devices", "id", first)).containsEntry("user_id", OTHER_USER_ID);
    }

    @Test
    void shouldReactivateADeactivatedDeviceWhenItsTokenIsRegisteredAgain() throws Exception {
        var token = DeviceTokenMother.token();
        var deviceId = seeder.seedDevice(USER_ID, token, DevicePlatform.IOS, false);

        var registered = register(USER_ID, token, "IOS");

        assertThat(registered).isEqualTo(deviceId);
        assertThat(seeder.row("user_devices", "id", deviceId))
                .containsEntry("active", true)
                .containsEntry("deactivated_at", null);
    }

    static Stream<Arguments> invalidTokenBodies() {
        return Stream.of(
                Arguments.of(Map.of("platform", "IOS")),
                Arguments.of(Map.of("token", "", "platform", "IOS")),
                Arguments.of(Map.of("token", "   ", "platform", "IOS")),
                Arguments.of(Map.of("token", DeviceTokenMother.tokenWithWhitespace(), "platform", "IOS")),
                Arguments.of(Map.of("token", DeviceTokenMother.oversizedToken(), "platform", "ANDROID"))
        );
    }

    @ParameterizedTest
    @MethodSource("invalidTokenBodies")
    void shouldRejectAnInvalidTokenWithInvalidDeviceToken(Map<String, String> body) throws Exception {
        mockMvc.perform(json(put(PATH), body).with(user(USER_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(INVALID_DEVICE_TOKEN))
                .andExpect(jsonPath("$.path").value(PATH));

        assertThat(seeder.count("user_devices")).isZero();
    }

    @Test
    void shouldNeverEchoTheTokenInTheErrorBody() throws Exception {
        mockMvc.perform(json(put(PATH), Map.of("token", "secret token", "platform", "IOS")).with(user(USER_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(not(containsString("secret"))));
    }

    @Test
    void shouldRejectAMissingOrUnknownPlatformWithAValidationError() throws Exception {
        mockMvc.perform(json(put(PATH), Map.of("token", DeviceTokenMother.token())).with(user(USER_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ApiErrorCode.VALIDATION_ERROR.name()))
                .andExpect(jsonPath("$.message").value("platform must not be null"));
        mockMvc.perform(json(put(PATH), Map.of("token", DeviceTokenMother.token(), "platform", "WINDOWS"))
                        .with(user(USER_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ApiErrorCode.VALIDATION_ERROR.name()));

        assertThat(seeder.count("user_devices")).isZero();
    }

    @Test
    void shouldAnswer401WithoutJwt() throws Exception {
        var body = Map.of("token", DeviceTokenMother.token(), "platform", "IOS");

        mockMvc.perform(json(put(PATH), body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value(ApiErrorCode.INVALID_JWT.name()));
        mockMvc.perform(json(delete(PATH), Map.of("token", DeviceTokenMother.token())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value(ApiErrorCode.INVALID_JWT.name()));

        assertThat(seeder.count("user_devices")).isZero();
    }

    @Test
    void shouldUnregisterTheCallersDevice() throws Exception {
        var token = DeviceTokenMother.token();
        var deviceId = seeder.seedDevice(USER_ID, token, DevicePlatform.IOS, true);

        mockMvc.perform(json(delete(PATH), Map.of("token", token)).with(user(USER_ID)))
                .andExpect(status().isNoContent());

        assertThat(seeder.row("user_devices", "id", deviceId)).isNull();
    }

    @Test
    void shouldAnswer204WithoutDeletingTheDeviceOfAnotherUser() throws Exception {
        var token = DeviceTokenMother.token();
        var deviceId = seeder.seedDevice(OTHER_USER_ID, token, DevicePlatform.ANDROID, true);

        mockMvc.perform(json(delete(PATH), Map.of("token", token)).with(user(USER_ID)))
                .andExpect(status().isNoContent());

        assertThat(seeder.row("user_devices", "id", deviceId)).containsEntry("user_id", OTHER_USER_ID);
    }

    @Test
    void shouldAnswer204ForAnUnknownToken() throws Exception {
        var otherDevice = seeder.seedDevice(USER_ID, DeviceTokenMother.token(), DevicePlatform.IOS, true);

        mockMvc.perform(json(delete(PATH), Map.of("token", DeviceTokenMother.token())).with(user(USER_ID)))
                .andExpect(status().isNoContent());

        assertThat(seeder.row("user_devices", "id", otherDevice)).isNotNull();
    }

    @Test
    void shouldRejectAnInvalidTokenOnUnregister() throws Exception {
        mockMvc.perform(json(delete(PATH), Map.of("token", " ")).with(user(USER_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(INVALID_DEVICE_TOKEN));
    }

    private UUID register(UUID userId, String token, String platform) throws Exception {
        var response = mockMvc.perform(json(put(PATH), Map.of("token", token, "platform", platform))
                        .with(user(userId)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.deviceId").isNotEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return UUID.fromString(jsonMapper.fromJson(response, Map.class).get("deviceId").toString());
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, Map<String, String> body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(jsonMapper.toJson(body));
    }

    private static RequestPostProcessor user(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString()));
    }
}
