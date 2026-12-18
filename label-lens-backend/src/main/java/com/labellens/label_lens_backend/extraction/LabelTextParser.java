package com.labellens.label_lens_backend.extraction;

import com.labellens.label_lens_backend.common.TextUtils;
import com.labellens.label_lens_backend.extraction.ocr.OcrResult;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Splits OCR text into label sections using common headings. It only moves text around
 * (and joins wrapped lines); it never adds or corrects words.
 */
@Component
public class LabelTextParser {

    enum Section { INGREDIENTS, NUTRITION, ALLERGENS, WARNINGS, MANUFACTURER, OTHER }

    private static final Pattern INGREDIENTS = Pattern.compile(
            "(?i)\\b(ingredients?|ingr[ée]dients?|composition|inci|zutaten|contents)\\s*[:：\\-–]");
    private static final Pattern NUTRITION = Pattern.compile(
            "(?i)^\\s*(nutrition(al)?(\\s+(information|facts|values|declaration|info))?|typical\\s+values|"
                    + "nutrient|energy\\b|calories\\b|per\\s+100\\s*(g|ml))");
    private static final Pattern ALLERGENS = Pattern.compile(
            "(?i)^\\s*(allergy\\s+advice|allergens?|allergen\\s+information|contains\\s*:|may\\s+contain|"
                    + "may\\s+also\\s+contain|produced\\s+in\\s+a\\s+factory|made\\s+in\\s+a\\s+factory)");
    private static final Pattern WARNINGS = Pattern.compile(
            "(?i)^\\s*(warnings?|caution|precautions?|keep\\s+out\\s+of\\s+(the\\s+)?reach|for\\s+external\\s+use|"
                    + "avoid\\s+contact|do\\s+not\\s|not\\s+suitable\\s+for|consult\\s+(a|your)\\s+(doctor|physician)|"
                    + "discontinue\\s+use|storage|store\\s+in)");
    private static final Pattern MANUFACTURER = Pattern.compile(
            "(?i)^\\s*(manufactured|mfd\\.?|mfg\\.?|marketed|distributed|packed|produced|imported|made)\\s+(by|for|in|at)\\b"
                    + "|^\\s*(manufacturer|marketer|distributor)\\s*[:：]");

    /** Packaging, date and batch lines end the current section (e.g. a pack-size line after the warnings). */
    private static final Pattern PACKAGING_OR_DATES = Pattern.compile(
            "(?i)^\\s*((best\\s+before|use\\s+by|exp(iry)?(\\s+date)?|mfg\\.?\\s+date|batch|lot|mrp)\\b|"
                    + "(packaging|bottle|jar|tube|cap|lid|pouch|carton|wrapper|sachet)\\b|recycl|\u267B|www\\.|https?://)");
    /**
     * Net-quantity lines ("200 ml", "Net wt 50 g"). Not applied inside nutrition tables or ingredient lists,
     * where wrapped lines can legitimately start with an amount ("500 mg").
     */
    private static final Pattern NET_QUANTITY = Pattern.compile(
            "(?i)^\\s*(net\\s+(wt|weight|qty|quantity|contents?|vol(ume)?)\\b|\u212E?\\s*\\d+([.,]\\d+)?\\s*"
                    + "(ml|cl|l|g|kg|mg|oz|fl\\.?\\s*oz)\\b)");

    public LabelFields parse(OcrResult ocr) {
        return parse(ocr.text(), suggestProductName(ocr).orElse(null));
    }

    public LabelFields parse(String rawText, String productNameSuggestion) {
        String text = tidy(rawText);
        if (text.isEmpty()) {
            return LabelFields.empty();
        }
        List<String> lines = List.of(text.split("\n", -1));
        StringBuilder ingredients = new StringBuilder();
        StringBuilder nutrition = new StringBuilder();
        StringBuilder allergens = new StringBuilder();
        StringBuilder warnings = new StringBuilder();
        StringBuilder manufacturer = new StringBuilder();
        StringBuilder other = new StringBuilder();
        Section current = Section.OTHER;
        boolean foundIngredients = false;

        for (String raw : lines) {
            String line = raw.strip();
            if (line.isEmpty()) {
                current = Section.OTHER; // a blank line ends a section
                append(other, "", true);
                continue;
            }
            Matcher ingredientHeading = INGREDIENTS.matcher(line);
            if (ingredientHeading.find() && (ingredientHeading.start() == 0 || !foundIngredients)) {
                // Text before an inline "Ingredients:" heading belongs to whatever came before.
                if (ingredientHeading.start() > 0) {
                    append(other, line.substring(0, ingredientHeading.start()).strip(), true);
                }
                current = Section.INGREDIENTS;
                foundIngredients = true;
                append(ingredients, line.substring(ingredientHeading.start()).strip(), false);
                continue;
            }
            Section heading = classify(line);
            if (heading != null) {
                current = heading;
            } else if (PACKAGING_OR_DATES.matcher(line).find()
                    || (current != Section.NUTRITION && current != Section.INGREDIENTS
                    && NET_QUANTITY.matcher(line).find())) {
                current = Section.OTHER;
            }
            switch (current) {
                case INGREDIENTS -> append(ingredients, line, false);
                case NUTRITION -> append(nutrition, line, true);
                case ALLERGENS -> append(allergens, line, true);
                case WARNINGS -> append(warnings, line, true);
                case MANUFACTURER -> append(manufacturer, line, true);
                default -> append(other, line, true);
            }
        }

        String ingredientText = clean(ingredients.toString().replaceAll("(\\w)- (\\w)", "$1$2"));
        String otherText = clean(other.toString());
        if (!foundIngredients && otherText != null && looksLikeIngredientList(otherText)) {
            ingredientText = otherText.replaceAll("\\s*\\n\\s*", " ");
            otherText = null;
        }
        return new LabelFields(productNameSuggestion, ingredientText, clean(nutrition.toString()), clean(allergens.toString()),
                clean(warnings.toString()), clean(manufacturer.toString()), otherText);
    }

    /** The tallest confidently-read line near the top of the label is usually the product name. */
    Optional<String> suggestProductName(OcrResult ocr) {
        if (ocr.lines().isEmpty()) {
            return Optional.empty();
        }
        int maxBottom = ocr.lines().stream().mapToInt(l -> l.top() + l.height()).max().orElse(1);
        return ocr.lines().stream()
                .filter(l -> l.top() < maxBottom * 0.45)
                .filter(l -> l.confidence() >= 70)
                .filter(l -> l.text().chars().filter(Character::isLetter).count() >= 3)
                .filter(l -> !INGREDIENTS.matcher(l.text()).find() && classify(l.text()) == null)
                .filter(l -> l.text().length() <= 80)
                .max(Comparator.comparingInt(OcrResult.Line::height))
                .map(l -> l.text().strip());
    }

    private static Section classify(String line) {
        if (NUTRITION.matcher(line).find()) {
            return Section.NUTRITION;
        }
        if (ALLERGENS.matcher(line).find()) {
            return Section.ALLERGENS;
        }
        if (MANUFACTURER.matcher(line).find()) {
            return Section.MANUFACTURER;
        }
        if (WARNINGS.matcher(line).find()) {
            return Section.WARNINGS;
        }
        return null;
    }

    private static boolean looksLikeIngredientList(String text) {
        long commas = text.chars().filter(c -> c == ',').count();
        return commas >= 3 && TextUtils.splitIngredients(text).size() >= 4;
    }

    private static void append(StringBuilder target, String line, boolean keepLines) {
        if (line.isEmpty()) {
            if (target.length() > 0 && keepLines) {
                target.append('\n');
            }
            return;
        }
        if (target.length() > 0) {
            target.append(keepLines ? '\n' : ' ');
        }
        target.append(line);
    }

    static String tidy(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("\r", "").replaceAll("[ \\t]+", " ").replaceAll("\n{3,}", "\n\n").strip();
    }

    private static String clean(String value) {
        String cleaned = value == null ? null : value.replaceAll("\n{3,}", "\n\n").strip();
        return cleaned == null || cleaned.isEmpty() ? null : cleaned;
    }

    static List<String> sections(LabelFields fields) {
        List<String> names = new ArrayList<>();
        if (fields.ingredients() != null) names.add("ingredients");
        if (fields.nutrition() != null) names.add("nutrition");
        if (fields.allergens() != null) names.add("allergens");
        if (fields.warnings() != null) names.add("warnings");
        if (fields.manufacturer() != null) names.add("manufacturer");
        return names;
    }
}
