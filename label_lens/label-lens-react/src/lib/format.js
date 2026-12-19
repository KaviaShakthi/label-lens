export const CATEGORIES = [
  { value: "food", label: "Food & drink", icon: "apple" },
  { value: "supplement", label: "Supplement", icon: "pill" },
  { value: "cosmetic", label: "Skincare & cosmetics", icon: "sparkles" },
  { value: "personal_care", label: "Personal care", icon: "droplet" },
  { value: "household", label: "Household", icon: "home" },
  { value: "other", label: "Other", icon: "package" },
];

export const AUDIENCES = [
  { value: "adult", label: "Adult" },
  { value: "kids", label: "Child" },
  { value: "elder", label: "Older adult" },
];

export const SUITABILITY = {
  suitable: {
    label: "Suitable",
    long: "Suitable based on available information",
    tone: "good",
    icon: "check-circle",
  },
  caution: { label: "Caution", long: "Caution recommended", tone: "warn", icon: "alert-triangle" },
  not_suitable: {
    label: "Not suitable",
    long: "Not suitable based on a reported allergy or preference",
    tone: "bad",
    icon: "x-circle",
  },
  insufficient_information: {
    label: "Not enough info",
    long: "Insufficient information",
    tone: "neutral",
    icon: "help-circle",
  },
};

export const EVIDENCE_LEVEL = {
  established: { label: "Well-known concern", tone: "bad" },
  limited: { label: "Some evidence", tone: "warn" },
  context_dependent: { label: "Depends on use", tone: "info" },
};

export const CLAIM_ASSESSMENT = {
  supported: { label: "Backed by the label", tone: "good", icon: "check-circle" },
  partially_supported: { label: "Partly backed", tone: "info", icon: "info" },
  unverifiable: { label: "Can't check from the label", tone: "neutral", icon: "help-circle" },
  potentially_misleading: { label: "Could be misleading", tone: "warn", icon: "alert-triangle" },
  contradicted: { label: "The label says otherwise", tone: "bad", icon: "x-circle" },
};

export const RECYCLABILITY = {
  technically_recyclable: { label: "Technically recyclable", tone: "good" },
  limited: { label: "Limited recyclability", tone: "warn" },
  not_recyclable: { label: "Not recyclable", tone: "bad" },
  unknown: { label: "Recyclability unknown", tone: "neutral" },
};

export const DEPENDS_ON = {
  concentration: "How much is in it",
  exposure: "How you use it",
  individual_sensitivity: "Your sensitivity",
  source_or_processing: "How it's made",
  amount_consumed: "How much you have",
};

export const CONFLICT_TYPES = {
  allergy: "Allergy",
  sensitivity: "Sensitivity",
  dietary: "Dietary",
  preference: "Preference",
  health_consideration: "Health note",
  avoid_list: "On your avoid list",
};

export const SOURCES = {
  label_text: "Label text",
  image: "Photo",
  product_database: "Product database",
};

export function formatDate(value, withTime = true) {
  if (!value) return "";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "";
  return date.toLocaleString(undefined, {
    day: "numeric",
    month: "short",
    year: "numeric",
    ...(withTime ? { hour: "numeric", minute: "2-digit" } : {}),
  });
}

export function relativeDate(value) {
  const date = new Date(value);
  const diff = (Date.now() - date.getTime()) / 1000;
  if (Number.isNaN(diff)) return "";
  if (diff < 60) return "Just now";
  if (diff < 3600) return `${Math.floor(diff / 60)} min ago`;
  if (diff < 86400) return `${Math.floor(diff / 3600)} h ago`;
  if (diff < 86400 * 7) return `${Math.floor(diff / 86400)} d ago`;
  return formatDate(value, false);
}

export function categoryLabel(value) {
  return CATEGORIES.find((c) => c.value === value)?.label ?? "Other";
}
