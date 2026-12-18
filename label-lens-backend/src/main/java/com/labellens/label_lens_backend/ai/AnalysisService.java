package com.labellens.label_lens_backend.ai;

import com.labellens.label_lens_backend.ai.llm.LlmRequest;
import com.labellens.label_lens_backend.ai.llm.LlmResponse;
import com.labellens.label_lens_backend.ai.llm.LlmRouter;
import com.labellens.label_lens_backend.common.ApiException;
import com.labellens.label_lens_backend.profile.ProfileContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Analysis stage: verified label TEXT + relevant profile -> LLM -> validation -> deterministic checks.
 * No images are sent here; image reading happens earlier in the extraction stage.
 * Malformed or truncated output triggers one repair attempt before failing.
 */
@Service
public class AnalysisService {

    private static final Logger log = LoggerFactory.getLogger(AnalysisService.class);
    private static final int MAX_ATTEMPTS = 2;

    private final LlmRouter llmRouter;
    private final AnalysisPromptBuilder promptBuilder;
    private final AnalysisResponseParser parser;
    private final SuitabilityGuard suitabilityGuard;

    public AnalysisService(LlmRouter llmRouter, AnalysisPromptBuilder promptBuilder,
                           AnalysisResponseParser parser, SuitabilityGuard suitabilityGuard) {
        this.llmRouter = llmRouter;
        this.promptBuilder = promptBuilder;
        this.parser = parser;
        this.suitabilityGuard = suitabilityGuard;
    }

    public record AnalysisInput(
            Map<String, Object> promptInput,
            AnalysisResponseParser.Evidence evidence,
            ProfileContext profile
    ) {
    }

    public record AnalysisOutcome(AnalysisResult result, String provider, String model, boolean fallbackUsed) {
    }

    public AnalysisOutcome analyze(AnalysisInput input) {
        String problem = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            String userMessage = problem == null
                    ? promptBuilder.userMessage(input.promptInput())
                    : promptBuilder.repairMessage(input.promptInput(), problem);
            LlmResponse response;
            try {
                response = llmRouter.complete(LlmRequest.text("analysis", promptBuilder.systemPrompt(),
                        userMessage, 4096, 0.1));
            } catch (ApiException e) {
                if ("AI_INVALID_RESPONSE".equals(e.getCode()) && attempt < MAX_ATTEMPTS) {
                    problem = "the JSON was invalid";
                    continue;
                }
                throw e;
            }
            try {
                if (response.truncated()) {
                    throw new MalformedAiResponseException("the response was cut off before it finished");
                }
                AnalysisResult parsed = parser.parse(response.content(), input.evidence(), response.model());
                AnalysisResult guarded = suitabilityGuard.apply(parsed, input.profile(), input.evidence().ingredientsText());
                return new AnalysisOutcome(guarded, response.provider(), response.model(), response.fallbackUsed());
            } catch (MalformedAiResponseException e) {
                problem = e.getMessage();
                log.warn("Unusable AI analysis from {} (attempt {}/{}): {}", response.provider(), attempt, MAX_ATTEMPTS, problem);
            }
        }
        throw new ApiException(HttpStatus.BAD_GATEWAY, "AI_INVALID_RESPONSE",
                "The AI returned a response Label Lens could not validate (" + problem
                        + "). Nothing was saved. Please try again.");
    }
}
