import { useEffect, useMemo, useState } from "react";
import { useLocation } from "react-router-dom";
import Icon from "../Components/Icon";
import TagInput from "../Components/TagInput";
import { Alert, Button, ChoiceChips, ErrorState, Field, SectionHeader, SkeletonCard, Toggle } from "../Components/ui";
import { profileApi } from "../Service/api";

const LIST_FIELDS = [
  "foodAllergies",
  "ingredientAllergies",
  "skinSensitivities",
  "otherSensitivities",
  "healthConsiderations",
  "dietaryRestrictions",
  "dietaryPreferences",
  "preferredIngredients",
  "avoidIngredients",
  "otherPreferences",
];

const EMPTY = {
  name: "",
  ageGroup: "",
  region: "",
  additionalNotes: "",
  currentDietPlan: "",
  ...Object.fromEntries(LIST_FIELDS.map((key) => [key, []])),
  crueltyFree: false,
  organic: false,
  fragranceFree: false,
  shareHealthWithAi: true,
};

const AGE_GROUPS = [
  ["", "Prefer not to say"],
  ["under-18", "Under 18"],
  ["18-24", "18–24"],
  ["25-34", "25–34"],
  ["35-44", "35–44"],
  ["45-54", "45–54"],
  ["55-64", "55–64"],
  ["65-plus", "65+"],
];

const DIET_OPTIONS = ["Vegetarian", "Vegan", "Pescatarian", "Sugar-conscious", "Low-sodium", "Gluten-free", "Dairy-free", "Halal", "Kosher", "Low-fat", "High-protein", "Keto"].map(
  (label) => ({ value: label, label }),
);

const SUGGEST = {
  food: ["Peanuts", "Tree nuts", "Milk", "Eggs", "Wheat", "Gluten", "Soy", "Fish", "Shellfish", "Sesame", "Mustard", "Sulphites"],
  ingredient: ["Lanolin", "Latex", "Nickel", "Propolis", "Cocamidopropyl betaine", "Methylisothiazolinone"],
  skin: ["Fragrance", "Essential oils", "Alcohol (denat.)", "Sulfates", "Retinoids", "AHAs/BHAs"],
  other: ["Caffeine", "MSG", "Artificial sweeteners", "Histamine"],
  health: ["PCOS", "Diabetes", "Hypertension", "High cholesterol", "Pregnancy", "Eczema", "IBS", "Kidney condition"],
  restrictions: ["No alcohol", "No pork", "No beef", "No added sugar", "No caffeine"],
  avoid: ["Parabens", "Fragrance", "Palm oil", "Artificial colours", "Silicones", "Added sugar", "Sodium lauryl sulfate"],
  prefer: ["Hyaluronic acid", "Niacinamide", "Whole grains", "Ceramides", "Oats"],
  otherPrefs: ["Plastic-free packaging", "Refillable", "Locally made", "Recyclable packaging"],
};

function normalise(profile) {
  const merged = { ...EMPTY };
  for (const key of Object.keys(EMPTY)) {
    const value = profile?.[key];
    if (LIST_FIELDS.includes(key)) merged[key] = Array.isArray(value) ? value : [];
    else if (typeof EMPTY[key] === "boolean") merged[key] = key === "shareHealthWithAi" ? value !== false : value === true;
    else merged[key] = value ?? "";
  }
  return merged;
}

function readLegacySettings() {
  try {
    const legacy = JSON.parse(localStorage.getItem("labelLensSettings") || "null");
    if (!legacy) return null;
    const allergies = (legacy.allergies || "").split(",").map((a) => a.trim()).filter(Boolean);
    const diet = legacy.dietaryPreference && legacy.dietaryPreference !== "none" ? legacy.dietaryPreference : null;
    return allergies.length || diet ? { allergies, diet } : null;
  } catch {
    return null;
  }
}

export default function Profile() {
  const location = useLocation();
  const [saved, setSaved] = useState(null);
  const [form, setForm] = useState(EMPTY);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(null);
  const [saving, setSaving] = useState(false);
  const [notice, setNotice] = useState(location.state?.welcome ? { tone: "good", text: "Account created. Add any preferences you'd like Label Lens to consider; everything is optional." } : null);
  const [legacy, setLegacy] = useState(() => readLegacySettings());

  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let active = true;
    profileApi.get().then(
      (data) => {
        if (!active) return;
        const profile = normalise(data);
        setSaved(profile);
        setForm(profile);
        setLoading(false);
      },
      (error) => {
        if (!active) return;
        setLoadError(error);
        setLoading(false);
      },
    );
    return () => {
      active = false;
    };
  }, [attempt]);

  const load = () => {
    setLoadError(null);
    setLoading(true);
    setAttempt((value) => value + 1);
  };

  const dirty = useMemo(() => saved && JSON.stringify(saved) !== JSON.stringify(form), [saved, form]);

  useEffect(() => {
    if (!dirty) return undefined;
    const warn = (event) => {
      event.preventDefault();
      event.returnValue = "";
    };
    window.addEventListener("beforeunload", warn);
    return () => window.removeEventListener("beforeunload", warn);
  }, [dirty]);

  const set = (key) => (value) => setForm((current) => ({ ...current, [key]: value }));

  const save = async () => {
    setSaving(true);
    setNotice(null);
    try {
      const payload = { ...form, ageGroup: form.ageGroup || null };
      const profile = normalise(await profileApi.save(payload));
      setSaved(profile);
      setForm(profile);
      setNotice({ tone: "good", text: "Profile saved. New scans will use these preferences." });
    } catch (error) {
      setNotice({ tone: "bad", text: error.message });
    } finally {
      setSaving(false);
    }
  };

  const clearAll = async () => {
    if (!window.confirm("Remove all saved preferences from your profile?")) return;
    setSaving(true);
    try {
      const profile = normalise(await profileApi.clear());
      setSaved(profile);
      setForm(profile);
      setNotice({ tone: "good", text: "All preferences were removed." });
    } catch (error) {
      setNotice({ tone: "bad", text: error.message });
    } finally {
      setSaving(false);
    }
  };

  const importLegacy = () => {
    setForm((current) => ({
      ...current,
      foodAllergies: [...new Set([...current.foodAllergies, ...legacy.allergies])],
      dietaryPreferences: legacy.diet
        ? [...new Set([...current.dietaryPreferences, legacy.diet.charAt(0).toUpperCase() + legacy.diet.slice(1)])]
        : current.dietaryPreferences,
    }));
    localStorage.removeItem("labelLensSettings");
    setLegacy(null);
    setNotice({ tone: "info", text: "Imported your earlier settings. Review them and press Save." });
  };

  if (loadError) {
    return (
      <div className="page narrow">
        <ErrorState error={loadError} onRetry={load} title="Couldn't load your profile" />
      </div>
    );
  }

  return (
    <div className="page narrow profile-page">
      <header className="page-header">
        <div>
          <p className="eyebrow">Profile</p>
          <h1>Your preferences</h1>
          <p className="muted">Everything here is optional. Label Lens only uses it to personalise your analyses.</p>
        </div>
      </header>

      {notice && <Alert tone={notice.tone} onDismiss={() => setNotice(null)}>{notice.text}</Alert>}
      {legacy && (
        <Alert tone="info" title="Settings from the previous version found" action={<Button size="sm" variant="secondary" onClick={importLegacy}>Import them</Button>}>
          {[legacy.diet, ...legacy.allergies].filter(Boolean).join(", ")}
        </Alert>
      )}

      {loading ? (
        <div className="stack">
          <SkeletonCard lines={3} />
          <SkeletonCard lines={4} />
        </div>
      ) : (
        <>
          <section className="card form-card">
            <SectionHeader icon="user" title="About you" subtitle="Never sent to the AI except your age group and notes." />
            <div className="form-grid">
              <Field label="Name" htmlFor="p-name" optional>
                <input id="p-name" className="input" value={form.name} maxLength={80} onChange={(e) => set("name")(e.target.value)} />
              </Field>
              <Field label="Age group" htmlFor="p-age" optional>
                <select id="p-age" className="input" value={form.ageGroup} onChange={(e) => set("ageGroup")(e.target.value)}>
                  {AGE_GROUPS.map(([value, label]) => (
                    <option key={value} value={value}>{label}</option>
                  ))}
                </select>
              </Field>
              <Field label="Country or region" htmlFor="p-region" optional hint="Used only for general disposal guidance.">
                <input id="p-region" className="input" value={form.region} maxLength={80} onChange={(e) => set("region")(e.target.value)} placeholder="e.g. Karnataka, India" />
              </Field>
              <Field label="Notes for your analyses" htmlFor="p-notes" optional hint="Anything else Label Lens should consider.">
                <textarea id="p-notes" className="input" rows={2} maxLength={500} value={form.additionalNotes} onChange={(e) => set("additionalNotes")(e.target.value)} />
              </Field>
            </div>
          </section>

          <section className="card form-card">
            <SectionHeader icon="alert-triangle" tone="bad" title="Allergies & sensitivities" subtitle="Label Lens double-checks these against every ingredient list." />
            <div className="stack-lg">
              <TagInput label="Food allergies" values={form.foodAllergies} onChange={set("foodAllergies")} placeholder="e.g. peanuts" suggestions={SUGGEST.food} />
              <TagInput label="Ingredient allergies" values={form.ingredientAllergies} onChange={set("ingredientAllergies")} placeholder="e.g. lanolin" suggestions={SUGGEST.ingredient} />
              <TagInput label="Skin sensitivities" values={form.skinSensitivities} onChange={set("skinSensitivities")} placeholder="e.g. fragrance" suggestions={SUGGEST.skin} />
              <TagInput label="Other sensitivities" values={form.otherSensitivities} onChange={set("otherSensitivities")} placeholder="e.g. caffeine" suggestions={SUGGEST.other} />
            </div>
          </section>

          <section className="card form-card">
            <SectionHeader icon="heart" tone="info" title="Health considerations" subtitle="Optional and self-reported. Label Lens never diagnoses or recommends treatment." />
            <div className="stack-lg">
              <TagInput label="Conditions or considerations" values={form.healthConsiderations} onChange={set("healthConsiderations")} placeholder="e.g. PCOS" suggestions={SUGGEST.health} />
              <Toggle
                checked={form.shareHealthWithAi}
                onChange={set("shareHealthWithAi")}
                label="Include health considerations in AI analysis"
                description="When off, they stay saved in your profile but are never sent to the AI provider."
              />
            </div>
          </section>

          <section className="card form-card">
            <SectionHeader icon="apple" tone="good" title="Diet" subtitle="Used for food and supplement scans." />
            <div className="stack-lg">
              <div>
                <span className="field-label">Dietary preferences</span>
                <ChoiceChips options={DIET_OPTIONS} value={form.dietaryPreferences} onChange={set("dietaryPreferences")} multiple name="Dietary preferences" />
                {form.dietaryPreferences.filter((p) => !DIET_OPTIONS.some((o) => o.value === p)).length > 0 && (
                  <p className="field-hint">Also: {form.dietaryPreferences.filter((p) => !DIET_OPTIONS.some((o) => o.value === p)).join(", ")}</p>
                )}
              </div>
              <TagInput label="Dietary restrictions" values={form.dietaryRestrictions} onChange={set("dietaryRestrictions")} placeholder="e.g. no pork" suggestions={SUGGEST.restrictions} />
              <Field label="Current diet plan" htmlFor="p-plan" optional>
                <input id="p-plan" className="input" maxLength={200} value={form.currentDietPlan} onChange={(e) => set("currentDietPlan")(e.target.value)} placeholder="e.g. Mediterranean, low-GI" />
              </Field>
            </div>
          </section>

          <section className="card form-card">
            <SectionHeader icon="tag" title="Product preferences" subtitle="What you look for and what you'd rather avoid." />
            <div className="stack-lg">
              <div className="toggle-list">
                <Toggle checked={form.crueltyFree} onChange={set("crueltyFree")} label="Cruelty-free" description="Prefer products not tested on animals." />
                <Toggle checked={form.organic} onChange={set("organic")} label="Organic" description="Prefer certified organic products." />
                <Toggle checked={form.fragranceFree} onChange={set("fragranceFree")} label="Fragrance-free" description="Flag fragrance and listed fragrance components." />
              </div>
              <TagInput label="Ingredients to avoid" values={form.avoidIngredients} onChange={set("avoidIngredients")} placeholder="e.g. parabens" suggestions={SUGGEST.avoid} />
              <TagInput label="Preferred ingredients" values={form.preferredIngredients} onChange={set("preferredIngredients")} placeholder="e.g. niacinamide" suggestions={SUGGEST.prefer} />
              <TagInput label="Other preferences" values={form.otherPreferences} onChange={set("otherPreferences")} placeholder="e.g. plastic-free packaging" suggestions={SUGGEST.otherPrefs} />
            </div>
          </section>

          <section className="privacy-note">
            <Icon name="lock" size={18} />
            <p>
              For each scan, only the preferences relevant to that product type are shared with the AI. Your name and
              email are never shared. Each result shows which details were used.
            </p>
          </section>

          <div className="profile-danger">
            <Button variant="danger-ghost" icon="trash" onClick={clearAll} disabled={saving}>
              Clear all preferences
            </Button>
          </div>

          <div className={`save-bar ${dirty ? "is-visible" : ""}`} aria-hidden={!dirty}>
            <span>You have unsaved changes</span>
            <div className="save-bar-actions">
              <Button variant="ghost" onClick={() => setForm(saved)} disabled={saving} tabIndex={dirty ? 0 : -1}>
                Discard
              </Button>
              <Button onClick={save} loading={saving} tabIndex={dirty ? 0 : -1}>
                Save changes
              </Button>
            </div>
          </div>
        </>
      )}
    </div>
  );
}
