package com.labellens.label_lens_backend;

import com.labellens.label_lens_backend.ai.llm.LlmRouter;
import com.labellens.label_lens_backend.scan.ScanHistoryRepository;
import com.labellens.label_lens_backend.support.FakeGroqServer;
import com.labellens.label_lens_backend.support.FakeGroqServer.Reply;
import com.labellens.label_lens_backend.support.Fixtures;
import com.labellens.label_lens_backend.support.TestSessions;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.labellens.label_lens_backend.support.TestSessions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ApiIntegrationTest {

    static final FakeGroqServer PRIMARY;
    static final FakeGroqServer FALLBACK;

    static {
        try {
            PRIMARY = new FakeGroqServer();
            FALLBACK = new FakeGroqServer();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void providers(DynamicPropertyRegistry registry) {
        registry.add("labellens.llm.primary.base-url", PRIMARY::url);
        registry.add("labellens.llm.fallback.base-url", FALLBACK::url);
        registry.add("labellens.llm.fallback.api-key", () -> "test-fallback-key");
        registry.add("labellens.llm.fallback.model", () -> "fallback-text-model");
    }

    @AfterAll
    static void stop() {
        PRIMARY.close();
        FALLBACK.close();
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    ScanHistoryRepository scans;

    @Autowired
    LlmRouter router;

    @BeforeEach
    void reset() {
        PRIMARY.reset();
        FALLBACK.reset();
        router.clearCooldowns();
    }

    private Cookie register() throws Exception {
        return TestSessions.register(mvc, json);
    }

    private void saveProfile(Cookie session, Map<String, Object> profile) throws Exception {
        mvc.perform(as(put("/api/profile"), session).content(json.writeValueAsString(profile)))
                .andExpect(status().isOk());
    }

    private Map<String, Object> analyzeBody() {
        Map<String, Object> body = new HashMap<>();
        body.put("productName", "");
        body.put("category", "cosmetic");
        body.put("audience", "adult");
        body.put("ingredientsText", Fixtures.INGREDIENTS);
        body.put("otherLabelText", Fixtures.OTHER_TEXT);
        body.put("warningsText", "For external use only.");
        body.put("textSource", "manual");
        return body;
    }

    private JsonNode analyze(Cookie session) throws Exception {
        PRIMARY.enqueueContent(Fixtures.ANALYSIS);
        MvcResult result = mvc.perform(as(post("/api/analyze"), session).content(json.writeValueAsString(analyzeBody())))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }

    // ---------------------------------------------------------------- authentication & security

    @Test
    void publicHealthEndpointsAndProtectedApi() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.ai.available").value(true))
                .andExpect(jsonPath("$.ai.primaryConfigured").value(true))
                .andExpect(jsonPath("$.ai.fallbackConfigured").value(true))
                .andExpect(jsonPath("$.apiKey").doesNotExist());
        MvcResult health = mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andReturn();
        assertThat(health.getResponse().getContentAsString()).contains("UP").doesNotContain("groq").doesNotContain("key");
        mvc.perform(get("/actuator/env")).andExpect(result ->
                assertThat(result.getResponse().getStatus()).isIn(401, 403, 404));
        mvc.perform(get("/api/scans")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(get("/api/profile").cookie(new Cookie("LL_SESSION", "forged-token"))).andExpect(status().isUnauthorized());
    }

    @Test
    void sessionIsAnHttpOnlyCookieAndNeverInTheBody() throws Exception {
        String email = "cookie-" + UUID.randomUUID() + "@example.com";
        MvcResult result = mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", "secret123"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.email").value(email))
                .andExpect(jsonPath("$.token").doesNotExist())
                .andReturn();
        String setCookie = result.getResponse().getHeader("Set-Cookie");
        assertThat(setCookie).contains("LL_SESSION=").contains("HttpOnly").contains("SameSite=Lax").contains("Path=/");
        assertThat(result.getResponse().getContentAsString()).doesNotContain(result.getResponse().getCookie("LL_SESSION").getValue());
    }

    @Test
    void loginLogoutAndValidation() throws Exception {
        String email = "dup-" + UUID.randomUUID() + "@example.com";
        TestSessions.register(mvc, json, email);
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", "secret123"))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EMAIL_IN_USE"));
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "not-an-email", "password", "secret123"))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value("email"));
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "a" + email, "password", "onlyletters"))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", "wrongpass1"))))
                .andExpect(status().isUnauthorized());
        MvcResult login = mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email.toUpperCase(), "password", "secret123"))))
                .andExpect(status().isOk()).andReturn();
        Cookie session = login.getResponse().getCookie("LL_SESSION");
        mvc.perform(get("/api/auth/me").cookie(session)).andExpect(status().isOk()).andExpect(jsonPath("$.email").value(email));
        MvcResult logout = mvc.perform(as(post("/api/auth/logout"), session)).andExpect(status().isNoContent()).andReturn();
        assertThat(logout.getResponse().getHeader("Set-Cookie")).contains("Max-Age=0");
        mvc.perform(get("/api/auth/me").cookie(session)).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- profile

    @Test
    void profileCrudAndValidation() throws Exception {
        Cookie session = register();
        mvc.perform(get("/api/profile").cookie(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.foodAllergies").isEmpty());
        saveProfile(session, Map.of("foodAllergies", List.of(" Peanuts ", "peanuts", ""), "fragranceFree", true,
                "ageGroup", "25-34", "dietaryPreferences", List.of("Vegan", "Low-sodium")));
        mvc.perform(get("/api/profile").cookie(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.foodAllergies.length()").value(1))
                .andExpect(jsonPath("$.foodAllergies[0]").value("Peanuts"))
                .andExpect(jsonPath("$.dietaryPreferences.length()").value(2));
        mvc.perform(as(put("/api/profile"), session).content("{\"ageGroup\": \"ancient\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_AGE_GROUP"));
        mvc.perform(as(put("/api/profile"), session).content("{\"foodAllergies\": [\"<script>alert(1)</script>\"]}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(as(put("/api/profile"), session).content("{\"name\": \"" + "x".repeat(200) + "\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(as(put("/api/profile"), session).content("{\"foodAllergies\": \"peanuts\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(as(delete("/api/profile"), session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.foodAllergies").isEmpty());
    }

    // ---------------------------------------------------------------- analysis

    @Test
    void analysisIsPersonalisedValidatedAndSaved() throws Exception {
        Cookie session = register();
        saveProfile(session, Map.of("name", "Asha Secret", "foodAllergies", List.of("Tree nuts"),
                "healthConsiderations", List.of("PCOS"), "shareHealthWithAi", false, "avoidIngredients", List.of("parabens")));
        JsonNode scan = analyze(session);
        JsonNode analysis = scan.path("analysis");
        assertThat(analysis.path("userSuitability").path("status").stringValue()).isEqualTo("not_suitable");
        assertThat(analysis.path("userSuitability").path("conflicts").toString())
                .contains("Prunus Amygdalus Dulcis Oil").contains("label_lens_check");
        assertThat(analysis.path("confidenceAndEvidence").path("removedUnverifiedItems").intValue()).isEqualTo(3);
        assertThat(scan.path("processing").path("llmProvider").stringValue()).isEqualTo("groq");
        assertThat(scan.path("processing").path("llmFallbackUsed").booleanValue()).isFalse();
        assertThat(scan.path("processing").path("extractionMethod").stringValue()).isEqualTo("manual");
        assertThat(scan.path("labelInformation").path("warnings").stringValue()).isEqualTo("For external use only.");

        String prompt = PRIMARY.requests().get(0);
        assertThat(prompt).contains("Tree nuts").contains("parabens").contains("primary-text-model").doesNotContain("image_url");
        assertThat(prompt).doesNotContain("Asha").doesNotContain("@example.com").doesNotContain("PCOS");

        long id = scan.path("id").longValue();
        mvc.perform(get("/api/scans/" + id).cookie(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.userSuitability.status").value("not_suitable"));
        mvc.perform(get("/api/scans").cookie(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].suitabilityStatus").value("not_suitable"));
        mvc.perform(get("/api/scans/stats").cookie(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalScans").value(1));
    }

    @Test
    void missingProfileGivesInsufficientInformation() throws Exception {
        Cookie session = register();
        JsonNode scan = analyze(session);
        assertThat(scan.path("analysis").path("userSuitability").path("status").stringValue())
                .isEqualTo("insufficient_information");
        assertThat(PRIMARY.requests().get(0)).contains("userProfile\\\":null");
    }

    @Test
    void invalidRequestsNeverReachTheLlmOrUseTheRateLimit() throws Exception {
        Cookie session = register();
        Map<String, Object> body = analyzeBody();
        body.put("ingredientsText", "#@%~ Wtr, Glcrn ^^ ~~ |||| Phnxythnl §§ ¤¤ Mthylprbn ### xkcd");
        mvc.perform(as(post("/api/analyze"), session).content(json.writeValueAsString(body)))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("TEXT_QUALITY_LOW"));
        body = analyzeBody();
        body.put("ingredientsText", "   ");
        mvc.perform(as(post("/api/analyze"), session).content(json.writeValueAsString(body))).andExpect(status().isBadRequest());
        body = analyzeBody();
        body.put("category", "spaceship");
        mvc.perform(as(post("/api/analyze"), session).content(json.writeValueAsString(body)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_CATEGORY"));
        body = analyzeBody();
        body.put("extractionIds", List.of(UUID.randomUUID().toString()));
        mvc.perform(as(post("/api/analyze"), session).content(json.writeValueAsString(body))).andExpect(status().isNotFound());
        mvc.perform(as(post("/api/analyze"), session).content("{not json")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        assertThat(PRIMARY.requests()).isEmpty();
        analyze(session); // the slot was not consumed by any rejected request
    }

    @Test
    void malformedResponseIsRepairedOnce() throws Exception {
        Cookie session = register();
        PRIMARY.enqueueContent("This is not JSON at all");
        PRIMARY.enqueueContent(Fixtures.ANALYSIS);
        mvc.perform(as(post("/api/analyze"), session).content(json.writeValueAsString(analyzeBody())))
                .andExpect(status().isCreated());
        assertThat(PRIMARY.requests()).hasSize(2);
        assertThat(PRIMARY.requests().get(1)).contains("could not be used");
    }

    @Test
    void invalidLlmOutputFailsWithoutSaving() throws Exception {
        Cookie session = register();
        long before = scans.count();
        PRIMARY.enqueueContent("{\"unexpected\": true}");
        PRIMARY.enqueue(new Reply(200, FakeGroqServer.completion("{\"overallSummary\": \"cut", "length"), Map.of(), 0));
        mvc.perform(as(post("/api/analyze"), session).content(json.writeValueAsString(analyzeBody())))
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("AI_INVALID_RESPONSE"))
                .andExpect(header().exists("Retry-After"));
        assertThat(scans.count()).isEqualTo(before);
    }

    @Test
    void rateLimitedPrimaryFallsBackToSecondaryProvider() throws Exception {
        Cookie session = register();
        PRIMARY.enqueue(new Reply(429, "{}", Map.of("retry-after", "42"), 0));
        FALLBACK.enqueueContent(Fixtures.ANALYSIS);
        MvcResult result = mvc.perform(as(post("/api/analyze"), session).content(json.writeValueAsString(analyzeBody())))
                .andExpect(status().isCreated()).andReturn();
        JsonNode scan = json.readTree(result.getResponse().getContentAsString());
        assertThat(scan.path("processing").path("llmProvider").stringValue()).isEqualTo("fallback");
        assertThat(scan.path("processing").path("llmFallbackUsed").booleanValue()).isTrue();
        assertThat(FALLBACK.requests().get(0)).contains("fallback-text-model");
    }

    @Test
    void bothProvidersFailingReturnsServiceUnavailable() throws Exception {
        Cookie session = register();
        PRIMARY.enqueue(new Reply(500, "{}", Map.of(), 0));
        PRIMARY.enqueue(new Reply(500, "{}", Map.of(), 0));
        FALLBACK.enqueue(new Reply(503, "{}", Map.of(), 0));
        mvc.perform(as(post("/api/analyze"), session).content(json.writeValueAsString(analyzeBody())))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").isString());
    }

    @Test
    void bothProvidersRateLimitedReturns429() throws Exception {
        Cookie session = register();
        PRIMARY.enqueue(new Reply(429, "{}", Map.of("retry-after", "42"), 0));
        FALLBACK.enqueue(new Reply(429, "{}", Map.of("retry-after", "35"), 0));
        mvc.perform(as(post("/api/analyze"), session).content(json.writeValueAsString(analyzeBody())))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("AI_RATE_LIMITED"));
    }

    // ---------------------------------------------------------------- isolation & history

    @Test
    void usersCannotSeeOrChangeEachOthersData() throws Exception {
        Cookie alice = register();
        Cookie bob = register();
        saveProfile(alice, Map.of("foodAllergies", List.of("Sesame")));
        long aliceScan = analyze(alice).path("id").longValue();
        mvc.perform(get("/api/scans/" + aliceScan).cookie(bob)).andExpect(status().isNotFound());
        mvc.perform(as(delete("/api/scans/" + aliceScan), bob)).andExpect(status().isNotFound());
        mvc.perform(as(post("/api/scans/" + aliceScan + "/alternatives"), bob)).andExpect(status().isNotFound());
        mvc.perform(get("/api/scans").cookie(bob)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/profile").cookie(bob)).andExpect(status().isOk()).andExpect(jsonPath("$.foodAllergies").isEmpty());
        mvc.perform(as(delete("/api/scans"), bob)).andExpect(status().isNoContent());
        mvc.perform(get("/api/scans/" + aliceScan).cookie(alice)).andExpect(status().isOk());
    }

    @Test
    void historyCanBeDeletedPerScanAndCleared() throws Exception {
        Cookie session = register();
        long id = analyze(session).path("id").longValue();
        mvc.perform(as(delete("/api/scans/" + id), session)).andExpect(status().isNoContent());
        mvc.perform(get("/api/scans/" + id).cookie(session)).andExpect(status().isNotFound());
        mvc.perform(get("/api/scans").cookie(session)).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void alternativesReportDisabledLookupHonestly() throws Exception {
        Cookie session = register();
        long id = analyze(session).path("id").longValue();
        mvc.perform(as(post("/api/scans/" + id + "/alternatives"), session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("disabled")).andExpect(jsonPath("$.products").isEmpty());
    }

    @Test
    void deleteAccountRemovesDataAndClearsCookie() throws Exception {
        Cookie session = register();
        analyze(session);
        mvc.perform(as(delete("/api/account"), session).content("{\"password\": \"wrong-pass1\"}"))
                .andExpect(status().isBadRequest());
        MvcResult deleted = mvc.perform(as(delete("/api/account"), session).content("{\"password\": \"secret123\"}"))
                .andExpect(status().isNoContent()).andReturn();
        assertThat(deleted.getResponse().getHeader("Set-Cookie")).contains("Max-Age=0");
        mvc.perform(get("/api/auth/me").cookie(session)).andExpect(status().isUnauthorized());
    }
}
