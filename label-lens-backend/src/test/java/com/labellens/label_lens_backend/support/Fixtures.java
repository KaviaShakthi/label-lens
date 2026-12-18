package com.labellens.label_lens_backend.support;

/** Canned LLM outputs for tests only (the application itself never uses canned responses). */
public final class Fixtures {

    private Fixtures() {
    }

    public static final String INGREDIENTS = "Ingredients: Aqua, Glycerin, Cetearyl Alcohol, Phenoxyethanol, "
            + "Methylparaben, Parfum (Fragrance), Limonene, Almond Oil (Prunus Amygdalus Dulcis Oil), Citric Acid.";

    public static final String OTHER_TEXT = "100% Natural. Chemical-Free. Bottle: PET (1). Cap: PP (5).";

    /** Valid analysis that wrongly says "suitable" and includes one invented ingredient and one ungrounded claim. */
    public static final String ANALYSIS = """
            {"productName": "Glow Naturals Lotion", "productType": "body lotion",
             "overallSummary": "A moisturising lotion with glycerin and almond oil, preserved with parabens.",
             "harmfulIngredients": [
               {"name": "Methylparaben", "plainExplanation": "A preservative.", "reason": "Some people react to parabens.",
                "concerns": "Possible skin sensitisation.", "exposureNotes": "Low concentrations are permitted.",
                "evidenceLevel": "Limited", "allergyConflict": false, "allergyConflictNote": null, "evidence": "EU SCCS opinions"},
               {"name": "Triclosan", "plainExplanation": "Antibacterial.", "reason": "Invented by the model.",
                "concerns": "n/a", "exposureNotes": "n/a", "evidenceLevel": "established", "allergyConflict": false,
                "allergyConflictNote": null, "evidence": "none"}
             ],
             "goodIngredients": [
               {"name": "Glycerin", "plainExplanation": "Draws moisture into skin.", "purpose": "Humectant",
                "benefits": "Hydration", "whyIncluded": "Moisturising", "limitations": null}
             ],
             "ingredientsOfConcern": [
               {"name": "Parfum (Fragrance)", "plainExplanation": "Undisclosed scent mix.", "whyContextNeeded": "Components not listed.",
                "missingInformation": "Full fragrance composition", "dependsOn": ["individual_sensitivity", "bogus"]}
             ],
             "greenwashingAnalysis": [
               {"claim": "100% Natural", "source": "label_text", "assessment": "potentially misleading",
                "explanation": "Contains synthetic preservatives.", "evidenceNeeded": null},
               {"claim": "Vegan certified", "source": "label_text", "assessment": "supported",
                "explanation": "Invented claim.", "evidenceNeeded": null}
             ],
             "userSuitability": {"status": "suitable", "headline": "Looks fine", "summary": "No conflicts found.",
               "matches": [], "conflicts": [], "allergensPresent": [], "concerns": [], "missingInformation": []},
             "alternativeSearch": {"searchTerms": "body lotion", "productCategory": "cosmetic", "desiredAttributes": ["fragrance-free"]},
             "packagingDisposal": {"identified": true,
               "components": [
                 {"component": "Bottle", "material": "PET plastic", "plasticCode": "1", "recyclability": "technically_recyclable",
                  "evidence": "Bottle: PET (1)", "evidenceSource": "label_text"},
                 {"component": "Pump", "material": "Aluminium", "plasticCode": null, "recyclability": "technically_recyclable",
                  "evidence": "Pump: aluminium", "evidenceSource": "label_text"}
               ],
               "recyclingSymbols": [{"symbol": "PET 1", "meaning": "Polyethylene terephthalate"}],
               "steps": ["Empty the bottle", "Remove the cap"], "technicalRecyclability": "PET is widely recyclable.",
               "localAcceptance": "Check local rules.", "specialDisposal": null, "moreInfoNeeded": []},
             "limitations": ["Concentrations are not listed."],
             "confidenceAndEvidence": {"overallConfidence": "medium", "ingredientListCompleteness": "complete",
               "basis": ["User-verified ingredient text"], "notes": "Label-based only."}}
            """;
}
