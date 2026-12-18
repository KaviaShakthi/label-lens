package com.labellens.label_lens_backend.extraction;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LabelTextParserTest {

    private final LabelTextParser parser = new LabelTextParser();

    @Test
    void splitsCommonLabelSections() {
        String text = """
                CRUNCHY OAT BAR
                High in fibre
                Ingredients: Oats (45%), Glucose Syrup, Sugar, Palm Oil,
                Honey (3%), Salt, Emulsifier: Soy Lecithin.

                Allergy advice: For allergens see ingredients in bold.
                May contain nuts and milk.

                Nutrition Information per 100 g
                Energy 1850 kJ / 441 kcal
                Fat 17 g

                Store in a cool, dry place.
                Manufactured by: Oaty Foods Ltd, 12 Mill Road, Leeds, UK
                """;
        LabelFields fields = parser.parse(text, "CRUNCHY OAT BAR");
        assertThat(fields.productName()).isEqualTo("CRUNCHY OAT BAR");
        assertThat(fields.ingredients()).startsWith("Ingredients: Oats (45%)").contains("Soy Lecithin.").doesNotContain("\n");
        assertThat(fields.allergens()).contains("May contain nuts and milk.");
        assertThat(fields.nutrition()).contains("Energy 1850 kJ").contains("Fat 17 g");
        assertThat(fields.warnings()).contains("Store in a cool, dry place.");
        assertThat(fields.manufacturer()).contains("Oaty Foods Ltd");
        assertThat(fields.other()).contains("High in fibre");
    }

    @Test
    void neverInventsContentAndHandlesListsWithoutHeading() {
        LabelFields fields = parser.parse("Water, Glycerin, Niacinamide, Panthenol, Carbomer", null);
        assertThat(fields.ingredients()).isEqualTo("Water, Glycerin, Niacinamide, Panthenol, Carbomer");
        assertThat(parser.parse("", null).hasAnyText()).isFalse();
        LabelFields frontOnly = parser.parse("Super Shine Shampoo\nFor all hair types", null);
        assertThat(frontOnly.ingredients()).isNull();
        assertThat(frontOnly.other()).contains("Super Shine Shampoo");
    }

    @Test
    void packagingAndQuantityLinesDoNotExtendTheWarnings() {
        String text = """
                Warning: For external use only. Avoid contact with eyes.
                200 ml   Made in India   Bottle: PET (1)  Cap: PP (5)
                Best before: 12/2027
                """;
        LabelFields fields = parser.parse(text, null);
        assertThat(fields.warnings()).isEqualTo("Warning: For external use only. Avoid contact with eyes.");
        assertThat(fields.other()).contains("200 ml").contains("Best before: 12/2027");

        String nutrition = """
                Nutrition Information per 100 g
                Energy 1850 kJ
                100 g provides 12 g protein
                """;
        assertThat(parser.parse(nutrition, null).nutrition()).contains("100 g provides 12 g protein");

        String supplement = """
                Ingredients: Calcium carbonate, Vitamin C (ascorbic acid),
                500 mg magnesium oxide, bulking agent: cellulose.
                """;
        assertThat(parser.parse(supplement, null).ingredients()).contains("500 mg magnesium oxide");
    }
}
