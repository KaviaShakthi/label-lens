package com.labellens.label_lens_backend;

import com.labellens.label_lens_backend.extraction.ocr.OcrEngine;
import com.labellens.label_lens_backend.support.FakeGroqServer;
import com.labellens.label_lens_backend.support.FakeOcrEngine;
import com.labellens.label_lens_backend.support.Fixtures;
import com.labellens.label_lens_backend.support.TestImages;
import com.labellens.label_lens_backend.support.TestSessions;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.labellens.label_lens_backend.support.TestSessions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Upload -> OCR first -> vision fallback only when OCR fails -> clear error when both fail. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ExtractionIntegrationTest.FakeOcrConfig.class)
class ExtractionIntegrationTest {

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
    static void providers(DynamicPropertyRegistry registry) {
        registry.add("labellens.llm.primary.base-url", LLM::url);
    }

    @AfterAll
    static void stop() {
        LLM.close();
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    com.labellens.label_lens_backend.ai.llm.LlmRouter router;

    @Autowired
    ObjectMapper json;

    @Autowired
    FakeOcrEngine ocr;

    @Autowired
    OcrEngine injectedEngine;

    static final String OCR_TEXT = String.join("\n", TestImages.LABEL_LINES);
    static final String VISION_JSON = "{\"productName\": \"Glow Naturals\", \"ingredientsText\": \"INGREDIENTS: Aqua, "
            + "Glycerin, Methylparaben\", \"nutritionText\": null, \"allergenText\": null, \"warningsText\": \"For external use only.\", "
            + "\"manufacturerText\": null, \"otherText\": \"PET 1\", \"legibility\": \"partial\", \"issues\": [\"Bottom line is blurred\"]}";

    @BeforeEach
    void reset() {
        LLM.reset();
        router.clearCooldowns();
        ocr.reset();
    }

    private MockMultipartHttpServletRequestBuilder upload(byte[] bytes, String filename, String type) {
        MockMultipartHttpServletRequestBuilder builder = multipart("/api/extractions");
        builder.file(new MockMultipartFile("image", filename, type, bytes));
        return builder;
    }

    private JsonNode extract(Cookie session, byte[] image) throws Exception {
        MvcResult result = mvc.perform(upload(image, "label.png", "image/png").param("role", "label").cookie(session).with(csrf()))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }

    @Test
    void fakeOcrEngineIsActive() {
        assertThat(injectedEngine).isSameAs(ocr);
    }

    @Test
    void successfulOcrIsUsedWithoutCallingTheLlm() throws Exception {
        Cookie session = TestSessions.register(mvc, json);
        ocr.willReturn(OCR_TEXT, 91.5);
        JsonNode result = extract(session, TestImages.png(TestImages.label()));
        assertThat(result.path("method").stringValue()).isEqualTo("ocr");
        assertThat(result.path("ocr").path("status").stringValue()).isEqualTo("GOOD");
        assertThat(result.path("ocr").path("confidence").doubleValue()).isEqualTo(91.5);
        assertThat(result.path("vision").isNull()).isTrue();
        assertThat(result.path("fields").path("ingredients").stringValue()).startsWith("INGREDIENTS: Aqua").contains("Citric Acid.");
        assertThat(result.path("fields").path("warnings").stringValue()).contains("external use");
        assertThat(result.path("fields").path("manufacturer").stringValue()).contains("Glow Labs");
        assertThat(result.path("ingredientListFound").booleanValue()).isTrue();
        assertThat(LLM.requests()).as("no image may be sent to the LLM when OCR succeeds").isEmpty();
    }

    @Test
    void lowConfidenceOcrFallsBackToVisionModel() throws Exception {
        Cookie session = TestSessions.register(mvc, json);
        ocr.willReturn("Glow Naturals lotion ingredients aqua glycerin methylparaben and more words here", 31);
        LLM.enqueueContent(VISION_JSON);
        JsonNode result = extract(session, TestImages.png(TestImages.label()));
        assertThat(result.path("method").stringValue()).isEqualTo("vision");
        assertThat(result.path("ocr").path("status").stringValue()).isEqualTo("LOW_CONFIDENCE");
        assertThat(result.path("vision").path("provider").stringValue()).isEqualTo("groq");
        assertThat(result.path("fields").path("ingredients").stringValue()).isEqualTo("INGREDIENTS: Aqua, Glycerin, Methylparaben");
        assertThat(result.path("qualityNotes").toString()).contains("OCR could not read").contains("Bottom line is blurred");
        assertThat(LLM.requests()).hasSize(1);
        assertThat(LLM.requests().get(0)).contains("image_url").contains("primary-vision-model");
        assertThat(ocr.calls()).isEqualTo(2); // standard + enhanced preprocessing were both tried first
    }

    @Test
    void ocrCrashFallsBackToVision() throws Exception {
        Cookie session = TestSessions.register(mvc, json);
        ocr.willFail();
        LLM.enqueueContent(VISION_JSON);
        assertThat(extract(session, TestImages.png(TestImages.label())).path("method").stringValue()).isEqualTo("vision");
    }

    @Test
    void bothExtractionMethodsFailingAsksForAClearerPhoto() throws Exception {
        Cookie session = TestSessions.register(mvc, json);
        ocr.willReturn("", 0);
        LLM.enqueueContent("{\"ingredientsText\": null, \"otherText\": null, \"legibility\": \"none\", \"issues\": [\"No text visible\"]}");
        mvc.perform(upload(TestImages.png(TestImages.noise(900, 700)), "noise.png", "image/png").cookie(session).with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("EXTRACTION_FAILED"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("sharper, well-lit photo")))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("No readable text")));
    }

    @Test
    void busyVisionModelIsReportedAsTemporaryNotAsABadPhoto() throws Exception {
        Cookie session = TestSessions.register(mvc, json);
        ocr.willReturn("", 0);
        LLM.enqueue(new FakeGroqServer.Reply(429, "{}", Map.of("retry-after", "42"), 0));
        mvc.perform(upload(TestImages.png(TestImages.label()), "label.png", "image/png").cookie(session).with(csrf()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("VISION_UNAVAILABLE"))
                .andExpect(jsonPath("$.retryAfterSeconds").value(42))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("busy right now")))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("sharper"))));
    }

    @Test
    void invalidUploadsAreRejectedBeforeAnyProcessing() throws Exception {
        Cookie session = TestSessions.register(mvc, json);
        mvc.perform(upload("plain text".getBytes(StandardCharsets.UTF_8), "notes.png", "image/png").cookie(session).with(csrf()))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.code").value("UNSUPPORTED_IMAGE_TYPE"));
        mvc.perform(upload("GIF89a-------".getBytes(StandardCharsets.US_ASCII), "a.gif", "image/gif").cookie(session).with(csrf()))
                .andExpect(status().isUnsupportedMediaType());
        mvc.perform(upload(Arrays.copyOf(TestImages.jpeg(TestImages.label()), 500), "broken.jpg", "image/jpeg").cookie(session).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IMAGE_CORRUPTED"));
        mvc.perform(upload(new byte[0], "empty.png", "image/png").cookie(session).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IMAGE_REQUIRED"));
        mvc.perform(upload(new byte[3 * 1024 * 1024], "huge.jpg", "image/jpeg").cookie(session).with(csrf()))
                .andExpect(status().isContentTooLarge()).andExpect(jsonPath("$.code").value("IMAGE_TOO_LARGE"));
        mvc.perform(upload(TestImages.png(TestImages.noise(100, 80)), "tiny.png", "image/png").cookie(session).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IMAGE_TOO_SMALL"));
        mvc.perform(upload(TestImages.png(TestImages.solid(800, 600)), "blank.png", "image/png").cookie(session).with(csrf()))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("IMAGE_BLANK"));
        mvc.perform(multipart("/api/extractions").cookie(session).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IMAGE_REQUIRED"));
        mvc.perform(upload(TestImages.png(TestImages.label()), "x.png", "image/png").param("role", "selfie").cookie(session).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_ROLE"));
        assertThat(ocr.calls()).isZero();
        assertThat(LLM.requests()).isEmpty();
    }

    @Test
    void uploadsRequireAuthenticationAndCsrf() throws Exception {
        mvc.perform(upload(TestImages.png(TestImages.label()), "a.png", "image/png").with(csrf()))
                .andExpect(status().isUnauthorized());
        Cookie session = TestSessions.register(mvc, json);
        mvc.perform(upload(TestImages.png(TestImages.label()), "a.png", "image/png").cookie(session))
                .andExpect(status().isForbidden());
    }

    @Test
    void analysisUsesExtractionProvenanceAndSendsNoImages() throws Exception {
        Cookie session = TestSessions.register(mvc, json);
        ocr.willReturn(OCR_TEXT, 88.4);
        JsonNode extraction = extract(session, TestImages.png(TestImages.label()));
        Map<String, Object> body = new HashMap<>();
        body.put("category", "cosmetic");
        body.put("ingredientsText", Fixtures.INGREDIENTS);
        body.put("otherLabelText", Fixtures.OTHER_TEXT);
        body.put("extractionIds", List.of(extraction.path("id").stringValue()));
        body.put("textSource", "ocr");
        LLM.enqueueContent(Fixtures.ANALYSIS);
        MvcResult result = mvc.perform(as(post("/api/analyze"), session).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated()).andReturn();
        JsonNode scan = json.readTree(result.getResponse().getContentAsString());
        assertThat(scan.path("processing").path("extractionMethod").stringValue()).isEqualTo("ocr");
        assertThat(scan.path("processing").path("ocrConfidence").intValue()).isEqualTo(88);
        assertThat(scan.path("imageData").stringValue()).startsWith("data:image/jpeg;base64,");
        assertThat(LLM.requests()).hasSize(1);
        assertThat(LLM.requests().get(0)).doesNotContain("image_url").contains("\\\"extractionMethod\\\":\\\"ocr\\\"");
        mvc.perform(get("/api/scans").cookie(session)).andExpect(jsonPath("$[0].thumbnailData")
                .value(org.hamcrest.Matchers.startsWith("data:image/jpeg")));

        Cookie other = TestSessions.register(mvc, json);
        LLM.enqueueContent(Fixtures.ANALYSIS);
        mvc.perform(as(post("/api/analyze"), other).content(json.writeValueAsString(body))).andExpect(status().isNotFound());
    }

    @Test
    void userCanAskForAnAiReReadAfterOcr() throws Exception {
        Cookie session = TestSessions.register(mvc, json);
        ocr.willReturn(OCR_TEXT, 90);
        JsonNode extraction = extract(session, TestImages.png(TestImages.label()));
        assertThat(extraction.path("visionRetryAvailable").booleanValue()).isTrue();
        LLM.enqueueContent(VISION_JSON);
        mvc.perform(as(post("/api/extractions/" + extraction.path("id").stringValue() + "/vision"), session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.method").value("vision"))
                .andExpect(jsonPath("$.ocr.status").value("GOOD"));
        Cookie other = TestSessions.register(mvc, json);
        mvc.perform(as(post("/api/extractions/" + extraction.path("id").stringValue() + "/vision"), other))
                .andExpect(status().isNotFound());
    }
}
