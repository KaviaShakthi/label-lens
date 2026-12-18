package com.labellens.label_lens_backend;

import com.labellens.label_lens_backend.common.ApiException;
import com.labellens.label_lens_backend.extraction.ocr.OcrEngine;
import com.labellens.label_lens_backend.scan.AnalysisRateLimiter;
import com.labellens.label_lens_backend.support.FakeGroqServer;
import com.labellens.label_lens_backend.support.FakeOcrEngine;
import com.labellens.label_lens_backend.support.Fixtures;
import com.labellens.label_lens_backend.support.TestImages;
import com.labellens.label_lens_backend.support.TestSessions;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static com.labellens.label_lens_backend.support.TestSessions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Runs against a real MySQL 8 server. Enabled only when TEST_MYSQL_URL (+ TEST_MYSQL_USERNAME,
 * TEST_MYSQL_PASSWORD) is set, e.g. jdbc:mysql://127.0.0.1:3306/labellens_it
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(MySqlIntegrationTest.FakeOcrConfig.class)
@EnabledIfEnvironmentVariable(named = "TEST_MYSQL_URL", matches = ".+")
class MySqlIntegrationTest {

    static final FakeGroqServer LLM;

    static {
        try {
            LLM = new FakeGroqServer();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @TestConfiguration
    static class FakeOcrConfig {
        @Bean
        @Primary
        FakeOcrEngine fakeOcrEngine() {
            return new FakeOcrEngine();
        }
    }

    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("TEST_MYSQL_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("TEST_MYSQL_USERNAME"));
        registry.add("spring.datasource.password", () -> System.getenv("TEST_MYSQL_PASSWORD"));
        // Production placeholders: the real MySQL types, exactly as in application.properties
        registry.add("spring.flyway.placeholders.text_type", () -> "LONGTEXT");
        registry.add("spring.flyway.placeholders.blob_type", () -> "LONGBLOB");
        registry.add("labellens.llm.primary.base-url", LLM::url);
    }

    @AfterAll
    static void stop() {
        LLM.close();
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AnalysisRateLimiter limiter;

    @Autowired
    FakeOcrEngine ocr;

    @Autowired
    OcrEngine engine;

    @Test
    void flywaySchemaIsAppliedOnMySql() {
        String product = jdbc.queryForObject("SELECT VERSION()", String.class);
        assertThat(product).startsWith("8.");
        Integer applied = jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '1' AND success = 1", Integer.class);
        assertThat(applied).isEqualTo(1);
        List<String> tables = jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE()", String.class);
        assertThat(tables).map(String::toLowerCase)
                .contains("app_users", "auth_tokens", "user_profiles", "scan_history", "label_extractions");
        Integer foreignKeys = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.referential_constraints "
                + "WHERE constraint_schema = DATABASE()", Integer.class);
        // tokens, profiles, scans, extractions -> users; extractions -> scans
        assertThat(foreignKeys).isEqualTo(5);
    }

    @Test
    void fullFlowPersistsInMySql() throws Exception {
        Cookie session = TestSessions.register(mvc, json);
        mvc.perform(as(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/profile"), session)
                .content(json.writeValueAsString(Map.of("foodAllergies", List.of("Tree nuts"), "dietaryPreferences", List.of("Vegan")))))
                .andExpect(status().isOk());

        assertThat(engine).isSameAs(ocr);
        ocr.willReturn(String.join("\n", TestImages.LABEL_LINES), 90);
        MvcResult upload = mvc.perform(multipart("/api/extractions")
                        .file(new MockMultipartFile("image", "label.png", "image/png", TestImages.png(TestImages.label())))
                        .cookie(session).with(csrf()))
                .andExpect(status().isCreated()).andReturn();
        String extractionId = json.readTree(upload.getResponse().getContentAsString()).path("id").stringValue();
        Integer blobBytes = jdbc.queryForObject("SELECT LENGTH(image_jpeg) FROM label_extractions WHERE public_id = ?",
                Integer.class, extractionId);
        assertThat(blobBytes).isGreaterThan(1000);

        LLM.enqueueContent(Fixtures.ANALYSIS);
        MvcResult analyzed = mvc.perform(as(post("/api/analyze"), session).content(json.writeValueAsString(Map.of(
                        "category", "cosmetic", "ingredientsText", Fixtures.INGREDIENTS, "otherLabelText", Fixtures.OTHER_TEXT,
                        "extractionIds", List.of(extractionId)))))
                .andExpect(status().isCreated()).andReturn();
        JsonNode scan = json.readTree(analyzed.getResponse().getContentAsString());
        assertThat(scan.path("analysis").path("userSuitability").path("status").stringValue()).isEqualTo("not_suitable");
        long id = scan.path("id").longValue();
        mvc.perform(get("/api/scans/" + id).cookie(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.processing.extractionMethod").value("ocr"));
        mvc.perform(get("/api/scans").cookie(session)).andExpect(jsonPath("$[0].id").value(id));
        Long linked = jdbc.queryForObject("SELECT used_in_scan_id FROM label_extractions WHERE public_id = ?",
                Long.class, extractionId);
        assertThat(linked).isEqualTo(id);
    }

    @Test
    void rateLimiterAllowsExactlyOneOfManyConcurrentRequests() throws Exception {
        TestSessions.register(mvc, json, "race-" + System.nanoTime() + "@example.com");
        Long userId = jdbc.queryForObject("SELECT MAX(id) FROM app_users", Long.class);
        int threads = 12;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            Callable<Boolean> attempt = () -> {
                start.await();
                try {
                    limiter.acquire(userId);
                    return true;
                } catch (ApiException e) {
                    return false;
                }
            };
            results.add(pool.submit(attempt));
        }
        start.countDown();
        int granted = 0;
        for (Future<Boolean> result : results) {
            if (result.get()) {
                granted++;
            }
        }
        pool.shutdown();
        assertThat(granted).isEqualTo(1);
        assertThat(limiter.status(userId).retryAfterSeconds()).isBetween(58L, 60L);
    }
}
