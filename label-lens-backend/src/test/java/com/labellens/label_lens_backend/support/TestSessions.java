package com.labellens.label_lens_backend.support;

import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Registers users and builds authenticated, CSRF-protected requests for MockMvc tests. */
public final class TestSessions {

    public static final String PASSWORD = "secret123";

    private TestSessions() {
    }

    public static Cookie register(MockMvc mvc, ObjectMapper json) throws Exception {
        return register(mvc, json, "user-" + UUID.randomUUID() + "@example.com");
    }

    public static Cookie register(MockMvc mvc, ObjectMapper json, String email) throws Exception {
        MvcResult result = mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", PASSWORD, "displayName", "Asha"))))
                .andExpect(status().isCreated())
                .andReturn();
        Cookie session = result.getResponse().getCookie("LL_SESSION");
        assertThat(session).isNotNull();
        assertThat(session.isHttpOnly()).isTrue();
        return session;
    }

    public static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder builder, Cookie session) {
        return builder.cookie(session).with(csrf()).contentType(MediaType.APPLICATION_JSON);
    }
}
