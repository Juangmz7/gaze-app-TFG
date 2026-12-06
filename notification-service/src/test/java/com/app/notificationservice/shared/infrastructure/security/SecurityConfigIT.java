package com.app.notificationservice.shared.infrastructure.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.app.notificationservice.TestcontainersConfiguration;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class SecurityConfigIT {

    private static final String PROTECTED_PATH = "/api/notifications";
    // No controller serves it (GET /api/notifications is the inbox list since task 72)
    private static final String UNKNOWN_PATH = "/api/notifications/unknown/path";
    private static final String USER_ID = "8f9a3a6e-7c2a-4a8e-9b51-3f3d8f3c2d10";

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Autowired
    private WebApplicationContext webApplicationContext;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();
    }

    @Test
    void shouldAnswer401WithTheSharedErrorBodyWithoutToken() throws Exception {
        mockMvc.perform(get(PROTECTED_PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.errorCode").value(ApiErrorCode.INVALID_JWT.name()))
                .andExpect(jsonPath("$.path").value(PROTECTED_PATH))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void shouldAnswer401OnAnyNonHealthPathAndMethodWithoutToken() throws Exception {
        mockMvc.perform(post("/api/notifications/read"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value(ApiErrorCode.INVALID_JWT.name()));
        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldAnswer401WhenTheTokenIsRejected() throws Exception {
        when(jwtDecoder.decode(anyString())).thenThrow(new BadJwtException("Signed JWT rejected"));

        mockMvc.perform(get(PROTECTED_PATH).header(HttpHeaders.AUTHORIZATION, "Bearer forged-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value(ApiErrorCode.INVALID_JWT.name()));
    }

    @Test
    void shouldExposeTheKubernetesProbesWithoutToken() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void shouldAnswer404WithTheSharedErrorBodyForAnAuthenticatedUnknownPath() throws Exception {
        mockMvc.perform(get(UNKNOWN_PATH).with(jwt().jwt(token -> token.subject(USER_ID))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value(ApiErrorCode.NOT_FOUND.name()))
                .andExpect(jsonPath("$.path").value(UNKNOWN_PATH));
    }
}
