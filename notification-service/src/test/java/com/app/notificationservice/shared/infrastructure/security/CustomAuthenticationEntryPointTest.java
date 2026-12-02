package com.app.notificationservice.shared.infrastructure.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class CustomAuthenticationEntryPointTest {

    @Test
    void shouldWriteUnauthorizedApiErrorBody() throws Exception {
        var entryPoint = new CustomAuthenticationEntryPoint(JsonMapper.builder().build());
        var request = new MockHttpServletRequest("GET", "/api/notifications");
        request.setRequestURI("/api/notifications");
        var response = new MockHttpServletResponse();

        entryPoint.commence(request, response, new InsufficientAuthenticationException("Full authentication is required"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString())
                .contains("\"status\":401")
                .contains("\"errorCode\":\"INVALID_JWT\"")
                .contains("\"path\":\"/api/notifications\"");
    }
}
