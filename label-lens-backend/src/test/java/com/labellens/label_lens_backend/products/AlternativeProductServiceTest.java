package com.labellens.label_lens_backend.products;

import com.labellens.label_lens_backend.ai.AllergenMatcher;
import com.labellens.label_lens_backend.ai.AnalysisResponseParser;
import com.labellens.label_lens_backend.ai.AnalysisResult;
import com.labellens.label_lens_backend.config.ProductLookupProperties;
import com.labellens.label_lens_backend.profile.UserProfile;
import com.labellens.label_lens_backend.scan.ProductCategory;
import com.labellens.label_lens_backend.support.Fixtures;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AlternativeProductServiceTest {

    private final List<String> queries = new ArrayList<>();

    private final ProductDatabaseClient fakeDatabase = new ProductDatabaseClient(
            new ProductLookupProperties(true, "test", 1, "http://x/search", "http://x", "http://x"),
            JsonMapper.builder().build()) {
        @Override
        public List<VerifiedProduct> search(String query, ProductCategory category, int pageSize) {
            queries.add(query);
            return List.of(
                    product("1", "Nutty Lotion", "Aqua, Glycerin, Almond Oil"),
                    product("2", "Plain Lotion", "Aqua, Glycerin, Cetearyl Alcohol, Phenoxyethanol"),
                    product("3", "Scented Lotion", "Aqua, Glycerin, Parfum"),
                    product("4", "No Ingredients Lotion", null));
        }
    };

    private static VerifiedProduct product(String code, String name, String ingredients) {
        return new VerifiedProduct(code, name, "Brand " + code, ingredients, List.of("cruelty free"), List.of(),
                List.of(), List.of(), null, ProductDatabaseClient.OBF, "https://example.org/product/" + code);
    }

    private AnalysisResult analysis() {
        AnalysisResponseParser parser = new AnalysisResponseParser(JsonMapper.builder().build());
        return parser.parse(Fixtures.ANALYSIS, new AnalysisResponseParser.Evidence(Fixtures.INGREDIENTS,
                Fixtures.OTHER_TEXT, null, false, null, true), "m");
    }

    @Test
    void returnsOnlyDatabaseProductsThatAvoidAllergensAndFlaggedIngredients() {
        UserProfile profile = new UserProfile();
        profile.setFoodAllergies(List.of("tree nuts"));
        profile.setFragranceFree(true);
        AlternativeProductService service = new AlternativeProductService(fakeDatabase, new AllergenMatcher());

        AlternativesResult result = service.find(new AlternativeProductService.Request(ProductCategory.COSMETIC,
                analysis(), Fixtures.INGREDIENTS, "Original", null, profile));

        assertThat(result.status()).isEqualTo("found");
        assertThat(result.products()).extracting(AlternativesResult.AlternativeProduct::name)
                .containsExactly("Plain Lotion");
        AlternativesResult.AlternativeProduct plain = result.products().get(0);
        assertThat(plain.brand()).isEqualTo("Brand 2");
        assertThat(plain.sourceUrl()).isEqualTo("https://example.org/product/2");
        assertThat(plain.whyBetterMatch()).anyMatch(r -> r.contains("Methylparaben"));
        assertThat(plain.differences()).anyMatch(d -> d.contains("does not by itself mean safer"));
    }

    @Test
    void searchQueriesDropAttributesAndAddSpellingVariants() {
        AnalysisResult base = analysis();
        AnalysisResult withTerms = new AnalysisResult(base.schemaVersion(), base.productName(), "Moisturising Lotion",
                base.overallSummary(), base.harmfulIngredients(), base.goodIngredients(), base.ingredientsOfConcern(),
                base.greenwashingAnalysis(), base.userSuitability(),
                new AnalysisResult.AlternativeSearch("fragrance-free moisturiser", null, List.of()),
                base.packagingDisposal(), base.limitations(), base.confidenceAndEvidence());
        List<String> variants = AlternativeProductService.searchQueries(new AlternativeProductService.Request(
                ProductCategory.COSMETIC, withTerms, "", null, null, null));
        assertThat(variants).contains("moisturiser", "moisturizer", "moisturising lotion");
    }

    @Test
    void unsupportedCategoriesAreReportedInsteadOfGuessing() {
        AlternativeProductService service = new AlternativeProductService(fakeDatabase, new AllergenMatcher());
        AlternativesResult result = service.find(new AlternativeProductService.Request(ProductCategory.HOUSEHOLD,
                analysis(), Fixtures.INGREDIENTS, "x", null, null));
        assertThat(result.status()).isEqualTo("unsupported_category");
        assertThat(result.products()).isEmpty();
        assertThat(queries).isEmpty();
    }

    @Test
    void ignoresGenericQueriesAndOtherProductTypes() {
        AnalysisResult base = analysis();
        AnalysisResult generic = new AnalysisResult(base.schemaVersion(), null, "Food or drink", base.overallSummary(),
                base.harmfulIngredients(), base.goodIngredients(), base.ingredientsOfConcern(),
                base.greenwashingAnalysis(), base.userSuitability(),
                new AnalysisResult.AlternativeSearch("chocolate spread", null, List.of()),
                base.packagingDisposal(), base.limitations(), base.confidenceAndEvidence());
        List<String> variants = AlternativeProductService.searchQueries(new AlternativeProductService.Request(
                ProductCategory.FOOD, generic, "", null, null, null));
        assertThat(variants).containsExactly("chocolate spread");
        assertThat(AlternativeProductService.isSameProductType(product("9", "Ready to drink meal", "x"), variants)).isFalse();
        assertThat(AlternativeProductService.isSameProductType(product("8", "Hazelnut Spread", "x"), variants)).isTrue();
    }
}
