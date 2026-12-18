package com.labellens.label_lens_backend;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The real browser flow with the production CSRF configuration (cookie repository), in its own
 * application context: spring-security-test's csrf() helper (used elsewhere) replaces the repository.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "labellens.test.context-id=csrf-cookie-flow")
class CsrfCookieFlowTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Test
    void stateChangingRequestsNeedTheXsrfCookieEchoedInTheHeader() throws Exception {
        String credentials = json.writeValueAsString(Map.of("email", "x@example.com", "password", "secret123"));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));

        MvcResult csrfResult = mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk())
                .andExpect(jsonPath("$.headerName").value("X-XSRF-TOKEN")).andReturn();
        Cookie xsrf = csrfResult.getResponse().getCookie("XSRF-TOKEN");
        assertThat(xsrf).isNotNull();
        assertThat(xsrf.isHttpOnly()).as("the SPA must be able to read the CSRF cookie").isFalse();
        assertThat(xsrf.getAttribute("SameSite")).isEqualTo("Lax");

        String email = "csrf-" + UUID.randomUUID() + "@example.com";
        MvcResult registered = mvc.perform(post("/api/auth/register").cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", "secret123"))))
                .andExpect(status().isCreated()).andReturn();
        Cookie session = registered.getResponse().getCookie("LL_SESSION");
        assertThat(session).isNotNull();
        assertThat(session.isHttpOnly()).isTrue();

        // Authenticated + correct CSRF header -> allowed
        mvc.perform(put("/api/profile").cookie(session, xsrf).header("X-XSRF-TOKEN", xsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"foodAllergies\": [\"Milk\"]}"))
                .andExpect(status().isOk());
        // Authenticated but missing / wrong CSRF header -> rejected (cross-site request forgery protection)
        mvc.perform(put("/api/profile").cookie(session, xsrf)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"foodAllergies\": []}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        mvc.perform(put("/api/profile").cookie(session, xsrf).header("X-XSRF-TOKEN", "forged")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"foodAllergies\": []}"))
                .andExpect(status().isForbidden());
        // Reads do not need the CSRF header
        mvc.perform(get("/api/profile").cookie(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.foodAllergies[0]").value("Milk"));
    }
}
