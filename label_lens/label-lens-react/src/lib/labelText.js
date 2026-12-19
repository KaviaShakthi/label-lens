/**
 * Client-side checks on the reviewed label text so problems are visible before anything is sent.
 * (OCR and section splitting happen on the server.) Nothing here changes or invents text.
 */
export function countIngredients(text) {
  const body = (text || "").replace(/^[\s\S]*?\b(ingredients?|ingr[ée]dients?|composition|inci)\s*[:-]/i, "");
  let depth = 0;
  let current = "";
  const items = [];
  for (const char of body) {
    if (char === "(" || char === "[") depth += 1;
    if ((char === ")" || char === "]") && depth > 0) depth -= 1;
    if ((char === "," || char === ";") && depth === 0) {
      if (/[a-z]/i.test(current)) items.push(current.trim());
      current = "";
    } else {
      current += char;
    }
  }
  if (/[a-z]/i.test(current)) items.push(current.trim());
  return items.length;
}

/** Same heuristic as the backend so the user is warned before the server rejects the text. */
export function looksGarbled(text) {
  const value = (text || "").trim();
  if (!value) return true;
  const chars = [...value].filter((c) => !/\s/.test(c));
  const letters = chars.filter((c) => /\p{L}/u.test(c)).length;
  const symbols = chars.filter((c) => !/[\p{L}\p{N}]/u.test(c) && !",.;:()[]%-/'&+*·•’".includes(c)).length;
  const words = value.split(/[^\p{L}]+/u).filter((w) => w.length >= 3);
  const nonWords = words.filter((w) => !/[aeiouyà-ÿ]/i.test(w)).length;
  const symbolRatio = chars.length ? symbols / chars.length : 1;
  const nonWordRatio = words.length ? nonWords / words.length : 1;
  return letters < 3 || symbolRatio > 0.12 || (words.length >= 4 && nonWordRatio > 0.35);
}

/**
 * Returns review warnings. level "block" requires explicit confirmation before analysis.
 */
export function assessText({ ingredients, confidence, foundHeading, source }) {
  const warnings = [];
  const text = (ingredients || "").trim();
  if (!text) {
    warnings.push({ level: "block", id: "empty", message: "No ingredient text yet. Scan the label or type the ingredients." });
    return warnings;
  }
  if (looksGarbled(text)) {
    warnings.push({
      level: "block",
      id: "garbled",
      message: "The text contains many unusual characters, which usually means the label was misread. Correct it before analysing.",
    });
  }
  if (source === "ocr" && typeof confidence === "number" && confidence < 65) {
    warnings.push({
      level: "warn",
      id: "confidence",
      message: `Parts of the photo were hard to read (${Math.round(confidence)}% clear). Compare the text with the photo carefully.`,
    });
  }
  if ((source === "ocr" || source === "vision") && foundHeading === false) {
    warnings.push({
      level: "info",
      id: "heading",
      message: "No ingredient list was recognised automatically. Make sure the box contains only the ingredient list.",
    });
  }
  if (/[,;(\-–]\s*$/.test(text) || (text.length > 25 && /[a-z]$/i.test(text) && source === "ocr")) {
    warnings.push({
      level: "warn",
      id: "truncated",
      message: "The list may be cut off at the end. Check that the photo shows the whole ingredient list.",
    });
  }
  const opens = (text.match(/\(/g) || []).length;
  const closes = (text.match(/\)/g) || []).length;
  if (opens !== closes) {
    warnings.push({ level: "warn", id: "brackets", message: "Brackets don't match, so part of the list may be missing." });
  }
  if (countIngredients(text) < 2) {
    warnings.push({ level: "warn", id: "short", message: "Only one ingredient was detected. Is the list complete?" });
  }
  return warnings;
}

/** Words that are typical for each product type, used to pre-select the type after a photo is read. */
const CATEGORY_HINTS = {
  cosmetic: [
    "aqua", "glycerin", "cetearyl", "parfum", "dimethicone", "phenoxyethanol", "paraben", "carbomer", "tocopheryl",
    "butyrospermum", "caprylic", "cetyl alcohol", "stearyl", "hyaluronic", "niacinamide", "panthenol", "allantoin",
    "for external use", "avoid contact with eyes", "lotion", "moisturis", "moisturiz", "serum", "spf",
  ],
  personal_care: [
    "shampoo", "conditioner", "toothpaste", "deodorant", "body wash", "shower gel", "hand wash", "soap",
    "sodium lauryl sulfate", "sodium laureth sulfate", "cocamidopropyl betaine", "sodium fluoride",
  ],
  food: [
    "sugar", "salt", "flour", "wheat", "milk", "cocoa", "oats", "honey", "emulsifier", "lecithin", "flavouring",
    "flavoring", "starch", "kcal", "protein", "carbohydrate", "per 100 g", "per 100g", "best before", "nutrition",
    "sweetener", "acidity regulator", "vegetable oil", "sunflower oil", "palm oil", "whey", "yeast", "vinegar",
  ],
  supplement: [
    "capsule", "tablet", "softgel", "food supplement", "dietary supplement", "daily dose", "recommended daily",
    "nrv", "do not exceed", "per serving",
  ],
  household: [
    "detergent", "bleach", "hypochlorite", "surfactant", "dishwasher", "laundry", "disinfect", "biocide",
    "fabric", "harmful to aquatic", "corrosive", "cleaner",
  ],
};

/**
 * Best guess of the product type from label text, or null when the text gives no clear signal.
 * Only a convenience: the user sees the guess and can change it.
 */
export function guessCategory(...texts) {
  const text = ` ${texts.filter(Boolean).join(" ").toLowerCase()} `;
  if (text.trim().length < 10) return null;
  const scores = Object.entries(CATEGORY_HINTS)
    .map(([category, words]) => [category, words.filter((word) => text.includes(word)).length])
    .sort((a, b) => b[1] - a[1]);
  const [best, second] = scores;
  return best[1] >= 2 && best[1] > second[1] ? best[0] : null;
}

