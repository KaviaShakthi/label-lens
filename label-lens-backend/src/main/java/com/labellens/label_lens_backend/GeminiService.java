package com.labellens.label_lens_backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class GeminiService {

    private static final String API_URL =
            "https://api.groq.com/openai/v1/chat/completions";

    private static final String MODEL =
            "qwen/qwen3.8-27b";

    @Value("${groq.api.key:}")
    private String groqApiKey;

    private final ObjectMapper objectMapper;

    private final HttpClient httpClient =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(30))
                    .build();

    public GeminiService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String analyzeProduct(
            MultipartFile image,
            String audience,
            String dietaryPreference,
            String allergies
    ) throws Exception {

        validateRequest(image, audience);

        if (groqApiKey == null
                || groqApiKey.isBlank()
                || groqApiKey.equals("YOUR_GROQ_API_KEY_HERE")) {

            throw new IllegalStateException(
                    "Groq API key is missing. Configure groq.api.key."
            );
        }

        String contentType = image.getContentType();

        if (contentType == null
                || !contentType.matches(
                "(?i)^image/(jpeg|png|webp)$"
        )) {
            throw new IllegalArgumentException(
                    "Unsupported image type. Use JPEG, PNG, or WEBP."
            );
        }

        byte[] imageBytes = image.getBytes();

        String imageDataUrl =
                "data:"
                        + contentType
                        + ";base64,"
                        + Base64.getEncoder()
                        .encodeToString(imageBytes);

        String prompt = buildPrompt(
                audience,
                dietaryPreference,
                allergies
        );

        // Build the Groq Chat Completions request.
        ObjectNode requestBody =
                objectMapper.createObjectNode();

        requestBody.put("model", MODEL);
        requestBody.put("temperature", 0.1);
        requestBody.put("max_completion_tokens", 4000);

        // Request a JSON object instead of Markdown or plain text.
        ObjectNode responseFormat =
                requestBody.putObject("response_format");

        responseFormat.put("type", "json_object");

        ArrayNode messages = requestBody.putArray("messages");

        ObjectNode message = messages.addObject();
        message.put("role", "user");

        ArrayNode content = message.putArray("content");

        ObjectNode textContent = content.addObject();
        textContent.put("type", "text");
        textContent.put("text", prompt);

        ObjectNode imageContent = content.addObject();
        imageContent.put("type", "image_url");

        ObjectNode imageUrl = imageContent.putObject("image_url");
        imageUrl.put("url", imageDataUrl);

        String requestJson =
                objectMapper.writeValueAsString(requestBody);

        System.out.println();
        System.out.println("========== GROQ IMAGE ANALYSIS ==========");
        System.out.println("Image: " + image.getOriginalFilename());
        System.out.println("Image type: " + contentType);
        System.out.println("Image size: " + imageBytes.length + " bytes");
        System.out.println("Audience: " + audience);
        System.out.println("Model: " + MODEL);
        System.out.println("Sending request to Groq...");

        HttpRequest request =
                HttpRequest.newBuilder()
                        .uri(URI.create(API_URL))
                        .timeout(Duration.ofSeconds(120))
                        .header(
                                "Authorization",
                                "Bearer " + groqApiKey.trim()
                        )
                        .header(
                                "Content-Type",
                                "application/json"
                        )
                        .POST(
                                HttpRequest.BodyPublishers
                                        .ofString(requestJson)
                        )
                        .build();

        HttpResponse<String> response;

        try {
            response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            throw new IllegalStateException(
                    "Groq request was interrupted.",
                    e
            );
        }

        int status = response.statusCode();

        System.out.println("Groq HTTP status: " + status);

        if (status < 200 || status >= 300) {

            // Log the API error, never the API key or image data.
            System.err.println("Groq API error:");
            System.err.println(response.body());

            switch (status) {
                case 400:
                    throw new IllegalStateException(
                            "Groq rejected the request. Check the backend "
                                    + "console for the API error."
                    );

                case 401:
                    throw new IllegalStateException(
                            "Groq authentication failed. Check groq.api.key."
                    );

                case 403:
                    throw new IllegalStateException(
                            "Groq denied access. Check account status "
                                    + "and model access."
                    );

                case 404:
                    throw new IllegalStateException(
                            "Groq endpoint or model was not found. "
                                    + "Check the API URL and model ID."
                    );

                case 413:
                    throw new IllegalStateException(
                            "The image or request is too large. "
                                    + "Upload a smaller image."
                    );

                case 429:
                    throw new IllegalStateException(
                            "Groq rate or usage limit reached. "
                                    + "Check your account limits."
                    );

                default:
                    if (status >= 500) {
                        throw new IllegalStateException(
                                "Groq server error. Try again later."
                        );
                    }

                    throw new IllegalStateException(
                            "Groq request failed with HTTP " + status + "."
                    );
            }
        }

        JsonNode responseJson =
                objectMapper.readTree(response.body());

        // Chat Completions returns content in choices[0].message.content.
        JsonNode choices = responseJson.path("choices");

        if (!choices.isArray() || choices.isEmpty()) {
            System.err.println(
                    "Groq response did not contain choices: "
                            + responseJson.toPrettyString()
            );

            throw new IllegalStateException(
                    "Groq returned no analysis choices."
            );
        }

        JsonNode messageNode =
                choices.get(0).path("message");

        String result = extractMessageContent(
                messageNode.path("content")
        );

        if (result == null || result.isBlank()) {
            System.err.println(
                    "Groq response: " + responseJson.toPrettyString()
            );

            throw new IllegalStateException(
                    "Groq returned an empty analysis. Try scanning again."
            );
        }

        result = cleanJsonResponse(result);

        JsonNode analysis;

        try {
            analysis = objectMapper.readTree(result);
        } catch (Exception e) {
            System.err.println("Groq returned invalid JSON:");
            System.err.println(result);

            throw new IllegalStateException(
                    "Groq returned invalid JSON. Try scanning again.",
                    e
            );
        }

        if (analysis == null || !analysis.isObject()) {
            throw new IllegalStateException(
                    "Groq returned JSON in an unexpected format."
            );
        }

        validateAnalysis(analysis);

        System.out.println("Groq analysis completed successfully.");
        System.out.println("Response length: " + result.length());
        System.out.println("========================================");

        return objectMapper.writeValueAsString(analysis);
    }

    private void validateRequest(
            MultipartFile image,
            String audience
    ) {

        if (image == null || image.isEmpty()) {
            throw new IllegalArgumentException(
                    "Please upload a product image."
            );
        }

        if (audience == null
                || !Set.of("adult", "kids", "elder").contains(
                audience.trim().toLowerCase(Locale.ROOT)
        )) {
            throw new IllegalArgumentException(
                    "Audience must be adult, kids, or elder."
            );
        }
    }

    private String buildPrompt(
            String audience,
            String dietaryPreference,
            String allergies
    ) {

        return """
                You are Label Lens, an AI system for analyzing product labels.

                Analyze the attached product image for the selected user.

                Audience: %s
                Dietary preference: %s
                Allergies: %s

                ANALYSIS INSTRUCTIONS

                1. Read all visible product-label text carefully.
                2. Identify the product name only when supported by the image.
                3. Extract every readable ingredient.
                4. Preserve ingredient percentages and INS additive numbers.
                5. Identify explicitly declared allergens.
                6. Compare ingredients against the user's stated allergies.
                7. Evaluate suitability for the selected audience.
                8. Consider the stated dietary preference.
                9. Explain ingredient purposes and possible concerns.
                10. Never invent ingredients, percentages, or certifications.
                11. Distinguish label facts from uncertain interpretations.
                12. If text cannot be read, explain that limitation.
                13. Do not diagnose medical conditions.
                14. Do not label an ingredient dangerous merely because
                    its name is unfamiliar.
                15. A safety score is a rough label-based assessment,
                    not a medical guarantee or official regulatory rating.
                16. If evidence is insufficient, clearly explain uncertainty.
                17. Do not claim an allergen is absent if the label does
                    not provide enough evidence to establish that.
                18. Do not invent health benefits or safety certifications.

                REQUIRED JSON STRUCTURE

                Return one JSON object with ALL these exact fields:

                {
                  "productName": "string",
                  "safetyScore": 0,
                  "summary": "string",
                  "ingredients": [
                    {
                      "name": "string",
                      "percentage": null,
                      "purpose": "string",
                      "concern": "none"
                    }
                  ],
                  "allergens": ["string"],
                  "dietaryMatch": {
                    "matches": null,
                    "reason": "string"
                  },
                  "audienceAnalysis": {
                    "suitable": null,
                    "reason": "string"
                  },
                  "warnings": ["string"],
                  "positivePoints": ["string"]
                }

                STRICT OUTPUT RULES

                - Include every required field, even when information is limited.
                - Do not rename or omit any field.
                - Use "Unknown" for an unavailable product name.
                - Use a clear explanation when label text is unreadable.
                - Use [] when no list items can be established.
                - Empty allergen or warning lists do not prove that a product
                  is allergen-free or completely safe.
                - safetyScore must be an integer from 0 to 100.
                - percentage must be a string or null.
                - concern must be one of: none, low, medium, high.
                - dietaryMatch.matches must be true, false, or null.
                - audienceAnalysis.suitable must be true, false, or null.
                - ingredients, allergens, warnings, and positivePoints
                  must be arrays.
                - dietaryMatch and audienceAnalysis must be objects.
                - Use valid JSON syntax with double quotes.
                - Return JSON only. No Markdown fences or commentary.
                """.formatted(
                audience,
                safeValue(dietaryPreference),
                safeValue(allergies)
        );
    }

    private String safeValue(String value) {

        if (value == null || value.isBlank()) {
            return "none specified";
        }

        return value.trim();
    }

    private String extractMessageContent(JsonNode content) {

        if (content == null || content.isNull()) {
            return null;
        }

        // Most Chat Completions responses return content as a string.
        if (content.isTextual()) {
            return content.asText();
        }

        // Also support responses where content is an array of text parts.
        if (content.isArray()) {
            StringBuilder result = new StringBuilder();

            for (JsonNode part : content) {
                JsonNode textNode = part.get("text");

                if (textNode != null && textNode.isTextual()) {
                    if (!result.isEmpty()) {
                        result.append("\n");
                    }

                    result.append(textNode.asText());
                }
            }

            return result.isEmpty() ? null : result.toString();
        }

        return null;
    }

    private String cleanJsonResponse(String text) {

        String cleaned = text.trim();

        if (cleaned.startsWith("```json")) {
            cleaned = cleaned.substring(7).trim();
        } else if (cleaned.startsWith("```")) {
            cleaned = cleaned.substring(3).trim();
        }

        if (cleaned.endsWith("```")) {
            cleaned = cleaned.substring(
                    0,
                    cleaned.length() - 3
            ).trim();
        }

        return cleaned;
    }

    private void validateAnalysis(JsonNode analysis) {

        String[] requiredFields = {
                "productName",
                "safetyScore",
                "summary",
                "ingredients",
                "allergens",
                "dietaryMatch",
                "audienceAnalysis",
                "warnings",
                "positivePoints"
        };

        List<String> missingFields = new ArrayList<>();

        for (String field : requiredFields) {
            JsonNode value = analysis.get(field);

            if (value == null || value.isNull() || value.isMissingNode()) {
                missingFields.add(field);
            } else if (value.isTextual() && value.asText().isBlank()) {
                missingFields.add(field);
            }
        }

        if (!missingFields.isEmpty()) {
            System.err.println("Incomplete Groq JSON response:");
            System.err.println(analysis.toPrettyString());

            throw new IllegalStateException(
                    "Groq's JSON is missing required fields: "
                            + String.join(", ", missingFields)
            );
        }

        JsonNode score = analysis.get("safetyScore");

        if (!score.isIntegralNumber()
                || score.asInt() < 0
                || score.asInt() > 100) {
            throw new IllegalStateException(
                    "Groq returned an invalid safetyScore. "
                            + "Expected an integer from 0 to 100."
            );
        }

        String[] requiredArrays = {
                "ingredients",
                "allergens",
                "warnings",
                "positivePoints"
        };

        for (String field : requiredArrays) {
            if (!analysis.get(field).isArray()) {
                throw new IllegalStateException(
                        "Groq returned an invalid '" + field
                                + "' field. Expected a JSON array."
                );
            }
        }

        String[] requiredObjects = {
                "dietaryMatch",
                "audienceAnalysis"
        };

        for (String field : requiredObjects) {
            if (!analysis.get(field).isObject()) {
                throw new IllegalStateException(
                        "Groq returned an invalid '" + field
                                + "' field. Expected a JSON object."
                );
            }
        }

        JsonNode dietaryMatch = analysis.get("dietaryMatch");
        JsonNode matches = dietaryMatch.get("matches");

        if (matches == null
                || !(matches.isBoolean() || matches.isNull())
                || !dietaryMatch.hasNonNull("reason")) {
            throw new IllegalStateException(
                    "Groq returned an invalid dietaryMatch object."
            );
        }

        JsonNode audienceAnalysis = analysis.get("audienceAnalysis");
        JsonNode suitable = audienceAnalysis.get("suitable");

        if (suitable == null
                || !(suitable.isBoolean() || suitable.isNull())
                || !audienceAnalysis.hasNonNull("reason")) {
            throw new IllegalStateException(
                    "Groq returned an invalid audienceAnalysis object."
            );
        }

        // Validate the structure of each ingredient.
        JsonNode ingredients = analysis.get("ingredients");

        for (JsonNode ingredient : ingredients) {

            if (!ingredient.isObject()
                    || !ingredient.hasNonNull("name")
                    || !ingredient.hasNonNull("purpose")
                    || !ingredient.hasNonNull("concern")) {
                throw new IllegalStateException(
                        "Groq returned an ingredient with missing fields."
                );
            }

            JsonNode percentage = ingredient.get("percentage");

            if (percentage == null
                    || !(percentage.isTextual() || percentage.isNull())) {
                throw new IllegalStateException(
                        "Ingredient percentage must be a string or null."
                );
            }

            String concern =
                    ingredient.get("concern").asText();

            if (!Set.of("none", "low", "medium", "high")
                    .contains(concern)) {
                throw new IllegalStateException(
                        "Ingredient concern must be none, low, medium, or high."
                );
            }
        }

        System.out.println("Groq analysis validation passed.");
    }
}