package com.labellens.label_lens_backend.products;

import com.labellens.label_lens_backend.common.ApiException;
import com.labellens.label_lens_backend.common.TextUtils;
import com.labellens.label_lens_backend.config.ProductLookupProperties;
import com.labellens.label_lens_backend.scan.ProductCategory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Read-only client for the Open Food Facts family of open databases:
 * Open Food Facts (food, supplements) and Open Beauty Facts (cosmetics, personal care).
 * Both are free, community-maintained and require no API key.
 */
@Component
public class ProductDatabaseClient {

    public static final String OFF = "Open Food Facts";
    public static final String OBF = "Open Beauty Facts";

    private static final Logger log = LoggerFactory.getLogger(ProductDatabaseClient.class);
    private static final String FIELDS = "code,product_name,brands,ingredients_text,labels_tags,allergens_tags,"
            + "categories_tags,packagings,image_front_small_url";
    private static final String SEARCH_FIELDS = "code,product_name,brands,ingredients_text,labels,allergens,"
            + "categories,packagings";

    private final ProductLookupProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public ProductDatabaseClient(ProductLookupProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.min(10, properties.timeoutSeconds())))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public boolean isEnabled() {
        return properties.enabled();
    }

    public static boolean supports(ProductCategory category) {
        return category != ProductCategory.HOUSEHOLD && category != ProductCategory.OTHER;
    }

    public static String sourceFor(ProductCategory category) {
        return category.isIngested() ? OFF : OBF;
    }

    /** Looks up one product by barcode. Empty when the product is not in the database. */
    public Optional<VerifiedProduct> lookupBarcode(String barcode, ProductCategory category) {
        requireEnabled();
        boolean food = category.isIngested() || !supports(category);
        String base = food ? properties.foodApiUrl() : properties.beautyApiUrl();
        String source = food ? OFF : OBF;
        String url = base + "/api/v2/product/" + barcode + ".json?fields=" + FIELDS;
        Optional<JsonNode> response = getJson(url);
        if (response.isPresent() && response.get().path("status").isNumber() && response.get().path("status").intValue() == 1) {
            return Optional.ofNullable(fromApiProduct(response.get().path("product"), barcode, source, base));
        }
        if (response.isEmpty() && food) {
            // The main API can be slow; the search service exposes the same records.
            Optional<JsonNode> document = getJson(properties.foodSearchUrl().replace("/search", "/document/") + barcode);
            if (document.isPresent() && document.get().path("code").isString()) {
                return Optional.ofNullable(fromSearchHit(document.get()));
            }
        }
        if (response.isEmpty()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "PRODUCT_DB_UNAVAILABLE",
                    source + " could not be reached right now. Please try again later.");
        }
        return Optional.empty();
    }

    /** Full-text search for candidate products. Throws when the database cannot be reached. */
    public List<VerifiedProduct> search(String query, ProductCategory category, int pageSize) {
        requireEnabled();
        String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8);
        List<VerifiedProduct> results = new ArrayList<>();
        if (category.isIngested()) {
            Optional<JsonNode> response = getJson(properties.foodSearchUrl() + "?q=" + encoded + "&page_size="
                    + pageSize + "&langs=en&fields=" + SEARCH_FIELDS);
            if (response.isPresent()) {
                for (JsonNode hit : response.get().path("hits")) {
                    VerifiedProduct product = fromSearchHit(hit);
                    if (product != null) {
                        results.add(product);
                    }
                }
                return results;
            }
            Optional<JsonNode> fallback = getJson(properties.foodApiUrl() + "/cgi/search.pl?search_terms=" + encoded
                    + "&search_simple=1&action=process&json=1&page_size=" + pageSize + "&fields=" + FIELDS);
            return fallback.map(json -> fromCgiResults(json, OFF, properties.foodApiUrl()))
                    .orElseThrow(() -> unavailable(OFF));
        }
        Optional<JsonNode> response = getJson(properties.beautyApiUrl() + "/cgi/search.pl?search_terms=" + encoded
                + "&search_simple=1&action=process&json=1&page_size=" + pageSize + "&fields=" + FIELDS);
        return response.map(json -> fromCgiResults(json, OBF, properties.beautyApiUrl()))
                .orElseThrow(() -> unavailable(OBF));
    }

    private List<VerifiedProduct> fromCgiResults(JsonNode json, String source, String base) {
        List<VerifiedProduct> results = new ArrayList<>();
        for (JsonNode product : json.path("products")) {
            VerifiedProduct parsed = fromApiProduct(product, null, source, base);
            if (parsed != null) {
                results.add(parsed);
            }
        }
        return results;
    }

    private VerifiedProduct fromApiProduct(JsonNode product, String fallbackCode, String source, String base) {
        String code = str(product.path("code"));
        if (code == null) {
            code = fallbackCode;
        }
        String name = str(product.path("product_name"));
        if (code == null || name == null) {
            return null;
        }
        return new VerifiedProduct(code, name, brand(product.path("brands")), str(product.path("ingredients_text")),
                tags(product.path("labels_tags")), tags(product.path("allergens_tags")),
                tags(product.path("categories_tags")), packaging(product.path("packagings")),
                str(product.path("image_front_small_url")), source, base + "/product/" + code);
    }

    private VerifiedProduct fromSearchHit(JsonNode hit) {
        String code = str(hit.path("code"));
        String name = str(hit.path("product_name"));
        if (code == null || name == null) {
            return null;
        }
        return new VerifiedProduct(code, name, brand(hit.path("brands")), str(hit.path("ingredients_text")),
                tags(hit.path("labels")), tags(hit.path("allergens")), tags(hit.path("categories")),
                packaging(hit.path("packagings")), null, OFF, properties.foodApiUrl() + "/product/" + code);
    }

    private Optional<JsonNode> getJson(String url) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(properties.timeoutSeconds()))
                .header("User-Agent", properties.userAgent())
                .header("Accept", "application/json")
                .GET()
                .build();
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 404) {
                return Optional.of(objectMapper.createObjectNode());
            }
            if (response.statusCode() != 200) {
                log.warn("Product database HTTP {} for {}", response.statusCode(), url);
                return Optional.empty();
            }
            return Optional.of(objectMapper.readTree(response.body()));
        } catch (IOException | JacksonException e) {
            log.warn("Product database request failed for {}: {}", url, e.toString());
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    private void requireEnabled() {
        if (!properties.enabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "PRODUCT_LOOKUP_DISABLED",
                    "Verified product lookup is turned off on this server.");
        }
    }

    private static ApiException unavailable(String source) {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "PRODUCT_DB_UNAVAILABLE",
                source + " could not be reached right now. Please try again later.");
    }

    private static String str(JsonNode node) {
        return node.isString() ? TextUtils.trimToNull(node.stringValue()) : null;
    }

    private static String brand(JsonNode node) {
        if (node.isString()) {
            return TextUtils.trimToNull(node.stringValue().split(",")[0]);
        }
        List<String> values = tags(node);
        return values.isEmpty() ? null : values.get(0);
    }

    /** "en:no-gluten" -> "no gluten"; "xx:Peanut Proud" -> "Peanut Proud". */
    static List<String> tags(JsonNode node) {
        List<String> values = new ArrayList<>();
        if (!node.isArray()) {
            return values;
        }
        for (JsonNode item : node) {
            if (item.isString()) {
                String value = item.stringValue().replaceFirst("^[a-z]{2}:", "").replace('-', ' ').strip();
                if (!value.isEmpty() && !values.contains(value)) {
                    values.add(value);
                }
            }
        }
        return values;
    }

    private static List<VerifiedProduct.PackagingPart> packaging(JsonNode node) {
        List<VerifiedProduct.PackagingPart> parts = new ArrayList<>();
        if (!node.isArray()) {
            return parts;
        }
        for (JsonNode item : node) {
            String material = clean(item.path("material"));
            String shape = clean(item.path("shape"));
            String recycling = clean(item.path("recycling"));
            if (material != null || shape != null) {
                parts.add(new VerifiedProduct.PackagingPart(material, shape, recycling));
            }
        }
        return parts;
    }

    private static String clean(JsonNode node) {
        String value = str(node);
        return value == null ? null : value.replaceFirst("^[a-z]{2}:", "").replace('-', ' ');
    }
}
