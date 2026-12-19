import { useEffect, useMemo, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import Icon from "../Components/Icon";
import { Alert, Badge, Button, ChoiceChips, Disclosure, ErrorState, Field, Skeleton, Spinner } from "../Components/ui";
import { AUDIENCES, CATEGORIES } from "../lib/format";
import { loadImage, prepareUpload, validateImageFile } from "../lib/image";
import { assessText, countIngredients, guessCategory } from "../lib/labelText";
import { extractionApi, productApi, scanApi } from "../Service/api";

const STEPS = ["Add photo", "Check text", "Analyse"];
const SOURCE_LABELS = {
  ocr: { label: "Read from your photo", icon: "scan", tone: "info" },
  vision: { label: "Read by AI, please check", icon: "sparkles", tone: "warn" },
  database: { label: "From a product database", icon: "shield-check", tone: "info" },
  manual: { label: "Typed by you", icon: "edit", tone: "info" },
};
const OCR_STATUS = {
  LOW_CONFIDENCE: "the text was unclear",
  INSUFFICIENT_TEXT: "only a little text was found",
  GARBLED: "the text came out jumbled",
  NO_TEXT: "no text was found",
  FAILED: "the text reader had a problem",
  UNAVAILABLE: "the text reader isn't available",
};
const EMPTY_FIELDS = { ingredients: "", nutrition: "", allergens: "", warnings: "", manufacturer: "", other: "" };
const EXTRA_FIELDS = ["allergens", "warnings", "nutrition", "manufacturer", "other"];

/** Plain-language title and advice for a failed upload; the server's full message stays available under "Details". */
function describeExtractionError(error) {
  switch (error?.code) {
    case "EXTRACTION_FAILED":
      return {
        title: "We couldn't read this photo",
        advice: "Try again with the ingredient list filling the frame, in good light and without glare. Or type the ingredients instead.",
        details: error.message,
      };
    case "VISION_UNAVAILABLE":
    case "AI_RATE_LIMITED":
    case "AI_UNAVAILABLE":
      return {
        title: "Our AI reader is busy right now",
        advice: "This photo was hard to read, and the AI reader that helps in that case is busy. Try again in a moment, or type the ingredients.",
        details: error.message,
      };
    case "EXTRACTION_RATE_LIMITED":
      return { title: "Too many photos at once", advice: error.message };
    case "NETWORK_ERROR":
      return { title: "Can't reach Label Lens", advice: error.message };
    default:
      return { title: "This photo can't be used", advice: error?.message ?? "Please try another photo." };
  }
}

function Stepper({ current }) {
  return (
    <ol className="stepper" aria-label="Scan progress">
      {STEPS.map((label, index) => (
        <li key={label} className={index < current ? "done" : index === current ? "current" : ""} aria-current={index === current ? "step" : undefined}>
          <span className="stepper-dot">{index < current ? <Icon name="check" size={14} strokeWidth={2.6} /> : index + 1}</span>
          <span className="stepper-label">{label}</span>
        </li>
      ))}
    </ol>
  );
}

function PhotoSlot({ title, description, photo, onSelect, onRemove, busy, busyLabel, large = false }) {
  const uploadRef = useRef(null);
  const cameraRef = useRef(null);
  const [dragging, setDragging] = useState(false);

  const handleFiles = (files) => {
    const file = files?.[0];
    if (file) onSelect(file);
  };

  return (
    <div
      className={`photo-slot ${large ? "photo-slot-large" : ""} ${dragging ? "is-dragging" : ""} ${photo ? "has-photo" : ""}`}
      onDragOver={(event) => {
        event.preventDefault();
        setDragging(true);
      }}
      onDragLeave={() => setDragging(false)}
      onDrop={(event) => {
        event.preventDefault();
        setDragging(false);
        handleFiles(event.dataTransfer.files);
      }}
    >
      <input ref={uploadRef} type="file" accept="image/jpeg,image/png,image/webp" hidden onChange={(e) => { handleFiles(e.target.files); e.target.value = ""; }} />
      <input ref={cameraRef} type="file" accept="image/*" capture="environment" hidden onChange={(e) => { handleFiles(e.target.files); e.target.value = ""; }} />
      {photo ? (
        <>
          <img src={photo.preview} alt={title} className="photo-preview" />
          {busy ? (
            <div className="photo-overlay" role="status">
              <Spinner size={22} />
              <span>{busyLabel ?? "Working…"}</span>
              <span className="mini-progress indeterminate">
                <span />
              </span>
            </div>
          ) : (
            <div className="photo-actions">
              <button type="button" className="chip-btn" onClick={() => uploadRef.current?.click()}>
                <Icon name="refresh" size={15} /> Replace
              </button>
              <button type="button" className="chip-btn" onClick={onRemove} aria-label={`Remove ${title}`}>
                <Icon name="trash" size={15} />
              </button>
            </div>
          )}
        </>
      ) : (
        <div className="photo-empty">
          <span className="photo-empty-icon">
            <Icon name={large ? "camera" : "image"} size={large ? 28 : 22} />
          </span>
          <strong>{title}</strong>
          <span className="muted small">{description}</span>
          <div className="photo-empty-actions">
            <Button type="button" size="sm" icon="upload" onClick={() => uploadRef.current?.click()}>
              Upload
            </Button>
            <Button type="button" size="sm" variant="secondary" icon="camera" onClick={() => cameraRef.current?.click()} className="camera-btn">
              Take photo
            </Button>
          </div>
          {large && <span className="drop-hint">or drag a photo here · JPEG, PNG, WEBP</span>}
        </div>
      )}
    </div>
  );
}

function useCountdown(initialSeconds) {
  const [seconds, setSeconds] = useState(initialSeconds);
  useEffect(() => {
    if (seconds <= 0) return undefined;
    const timer = setTimeout(() => setSeconds((value) => Math.max(0, value - 1)), 1000);
    return () => clearTimeout(timer);
  }, [seconds]);
  return [seconds, setSeconds];
}

export default function Scan() {
  const navigate = useNavigate();
  const [step, setStep] = useState(0);
  const [photos, setPhotos] = useState({ label: null, packaging: null });
  const [photoError, setPhotoError] = useState(null);
  const [category, setCategory] = useState("food");
  const [categoryGuessed, setCategoryGuessed] = useState(false);
  const [showPackaging, setShowPackaging] = useState(false);
  const [showBarcode, setShowBarcode] = useState(false);
  const [audience, setAudience] = useState("adult");
  const [productName, setProductName] = useState("");
  const [barcode, setBarcode] = useState("");
  const [lookup, setLookup] = useState({ status: "idle", product: null, error: null });
  const [fields, setFields] = useState(EMPTY_FIELDS);
  const [textSource, setTextSource] = useState("manual");
  const [extraction, setExtraction] = useState({ running: false, stage: "", error: null, retryAfter: null, label: null, packaging: null });
  const [visionRetry, setVisionRetry] = useState({ loading: false, error: null });
  const [acknowledged, setAcknowledged] = useState(false);
  const [analysis, setAnalysis] = useState({ status: "idle", error: null });
  const [waitSeconds, setWaitSeconds] = useCountdown(0);
  const abortRef = useRef(null);
  const photosRef = useRef(photos);

  useEffect(() => {
    photosRef.current = photos;
  }, [photos]);

  useEffect(
    () => () => {
      Object.values(photosRef.current).forEach((photo) => photo && URL.revokeObjectURL(photo.preview));
      abortRef.current?.abort();
    },
    [],
  );

  // On the review step, show how long until the next analysis is allowed (one per minute per user).
  useEffect(() => {
    if (step !== 1) return undefined;
    let active = true;
    scanApi.rateLimit().then(
      (status) => active && setWaitSeconds(status.retryAfterSeconds ?? 0),
      () => {},
    );
    return () => {
      active = false;
    };
  }, [step, setWaitSeconds]);

  const setField = (key) => (value) => setFields((current) => ({ ...current, [key]: value }));
  const labelResult = extraction.label;
  const warnings = useMemo(
    () =>
      assessText({
        ingredients: fields.ingredients,
        confidence: labelResult?.method === "ocr" ? labelResult?.ocr?.confidence : undefined,
        foundHeading: labelResult ? labelResult.ingredientListFound : undefined,
        source: textSource,
      }),
    [fields.ingredients, labelResult, textSource],
  );
  const blocking = warnings.filter((w) => w.level === "block");
  const needsAck = blocking.some((w) => w.id === "garbled");
  const canAnalyze = fields.ingredients.trim().length > 0 && (!needsAck || acknowledged) && waitSeconds === 0;
  const hasPhotos = Boolean(photos.label || photos.packaging);

  const selectPhoto = async (slot, file) => {
    setPhotoError(null);
    const problem = validateImageFile(file);
    if (problem) {
      setPhotoError(problem);
      return;
    }
    try {
      const image = await loadImage(file);
      setPhotos((current) => {
        if (current[slot]) URL.revokeObjectURL(current[slot].preview);
        return { ...current, [slot]: { file, image, preview: URL.createObjectURL(file) } };
      });
    } catch (error) {
      setPhotoError(error.message);
    }
  };

  const removePhoto = (slot) => {
    setPhotos((current) => {
      if (current[slot]) URL.revokeObjectURL(current[slot].preview);
      return { ...current, [slot]: null };
    });
  };

  const applyExtraction = (labelData, packagingData) => {
    const f = labelData?.fields ?? {};
    const pack = packagingData?.fields ?? {};
    const join = (...values) => values.filter((v) => v && v.trim()).join("\n\n");
    setFields({
      ingredients: f.ingredients ?? pack.ingredients ?? "",
      nutrition: join(f.nutrition, pack.nutrition),
      allergens: join(f.allergens, pack.allergens),
      warnings: join(f.warnings, pack.warnings),
      manufacturer: join(f.manufacturer, pack.manufacturer),
      other: join(f.other, pack.productName, pack.other),
    });
    if (!productName && (f.productName || pack.productName)) setProductName(f.productName || pack.productName);
    const methods = [labelData?.method, packagingData?.method];
    setTextSource(methods.includes("vision") ? "vision" : "ocr");
    setAcknowledged(false);
    const guess = guessCategory(f.ingredients, f.warnings, f.nutrition, f.other, f.productName, pack.other, pack.productName);
    if (guess) setCategory(guess);
    setCategoryGuessed(Boolean(guess));
  };

  /** Uploads the photo(s). The server runs OCR first and uses an AI image reader only if OCR fails. */
  const readLabel = async () => {
    if (!photos.label) return;
    setExtraction({ running: true, stage: "Reading your photo…", error: null, retryAfter: null, label: null, packaging: null });
    const hint = setTimeout(
      () => setExtraction((current) => (current.running ? { ...current, stage: "Still reading… if the text is hard to read, our AI reader takes a look." } : current)),
      9000,
    );
    try {
      const labelData = await extractionApi.extract(await prepareUpload(photos.label.file, photos.label.image), "label");
      let packagingData = null;
      let packagingError = null;
      if (photos.packaging) {
        setExtraction((current) => ({ ...current, stage: "Reading the front of the pack…" }));
        try {
          packagingData = await extractionApi.extract(await prepareUpload(photos.packaging.file, photos.packaging.image), "packaging");
        } catch (error) {
          packagingError = error.message;
        }
      }
      applyExtraction(labelData, packagingData);
      setExtraction({ running: false, stage: "", error: null, retryAfter: null, label: labelData, packaging: packagingData, packagingError });
      setStep(1);
    } catch (error) {
      setExtraction({ running: false, stage: "", error, retryAfter: error.retryAfter, label: null, packaging: null });
    } finally {
      clearTimeout(hint);
    }
  };

  const askAiToRead = async () => {
    if (!labelResult?.id) return;
    setVisionRetry({ loading: true, error: null });
    try {
      const updated = await extractionApi.visionRetry(labelResult.id);
      applyExtraction(updated, extraction.packaging);
      setExtraction((current) => ({ ...current, label: updated }));
      setVisionRetry({ loading: false, error: null });
    } catch (error) {
      setVisionRetry({ loading: false, error: error.message });
    }
  };

  const lookupBarcode = async () => {
    const code = barcode.replace(/\s/g, "");
    if (!/^\d{8,14}$/.test(code)) {
      setLookup({ status: "error", product: null, error: "Enter the 8–14 digit number under the barcode." });
      return;
    }
    setLookup({ status: "loading", product: null, error: null });
    try {
      setLookup({ status: "done", product: await productApi.lookup(code, category), error: null });
    } catch (error) {
      setLookup({ status: "error", product: null, error: error.message });
    }
  };

  const useDatabaseRecord = () => {
    const product = lookup.product;
    setFields({ ...EMPTY_FIELDS, ingredients: product.ingredientsText ?? "" });
    if (!productName) setProductName([product.brand, product.name].filter(Boolean).join(" "));
    setTextSource("database");
    setCategoryGuessed(false);
    setExtraction((current) => ({ ...current, label: null, packaging: null }));
    setAcknowledged(false);
    setStep(1);
  };

  const startManual = () => {
    setTextSource("manual");
    setCategoryGuessed(false);
    setExtraction((current) => ({ ...current, label: null, packaging: null, error: null }));
    setStep(1);
  };

  const analyze = async () => {
    setStep(2);
    setAnalysis({ status: "loading", error: null });
    const controller = new AbortController();
    abortRef.current = controller;
    try {
      const extractionIds = [extraction.label?.id, extraction.packaging?.id].filter(Boolean);
      const payload = {
        productName: productName.trim(),
        category,
        audience,
        ingredientsText: fields.ingredients.trim(),
        nutritionText: fields.nutrition.trim(),
        allergenText: fields.allergens.trim(),
        warningsText: fields.warnings.trim(),
        manufacturerText: fields.manufacturer.trim(),
        otherLabelText: fields.other.trim(),
        barcode: /^\d{8,14}$/.test(barcode.replace(/\s/g, "")) ? barcode.replace(/\s/g, "") : "",
        extractionIds,
        textSource: extractionIds.length ? undefined : textSource,
        textQualityAcknowledged: acknowledged,
      };
      const scan = await scanApi.analyze(payload, controller.signal);
      if (!scan?.id || !scan?.analysis) {
        throw Object.assign(new Error("The server returned an incomplete analysis. Please try again."), { code: "INVALID_RESPONSE" });
      }
      navigate(`/scans/${scan.id}`, { state: { scan } });
    } catch (error) {
      if (error.code === "CANCELLED") {
        setAnalysis({ status: "idle", error: null });
        setStep(1);
        return;
      }
      if (["TEXT_QUALITY_LOW", "VALIDATION_FAILED", "INGREDIENTS_REQUIRED", "EXTRACTION_EXPIRED"].includes(error.code)) {
        setAnalysis({ status: "idle", error: null });
        setStep(1);
        setVisionRetry({ loading: false, error: error.message });
        return;
      }
      if (error.code === "ANALYSIS_RATE_LIMITED" && error.retryAfter) {
        setWaitSeconds(error.retryAfter);
      }
      setAnalysis({ status: "error", error });
    } finally {
      abortRef.current = null;
    }
  };

  const extractionError = extraction.error;
  const extractionProblem = extractionError ? describeExtractionError(extractionError) : null;
  const sourceMeta = SOURCE_LABELS[textSource] ?? SOURCE_LABELS.manual;
  const filledExtras = EXTRA_FIELDS.filter((key) => fields[key].trim()).length;
  const quality = labelResult?.method === "ocr" ? labelResult.ocr?.confidence : null;
  const qualityTone = quality >= 80 ? "good" : quality >= 65 ? "warn" : "bad";
  const qualityLabel = { good: "Clear", warn: "Mostly clear", bad: "Hard to read" }[qualityTone];

  return (
    <div className="page scan-page">
      <header className="page-header">
        <div>
          <p className="eyebrow">New scan</p>
          <h1>Scan a product</h1>
        </div>
        <Stepper current={step} />
      </header>

      {step === 0 && (
        <div className="scan-start">
          <section className="card scan-start-card" aria-labelledby="photos-title">
            <div className="scan-start-head">
              <h2 id="photos-title" className="card-title">Photo of the ingredient list</h2>
              <p className="muted small">
                Fit the whole list in the photo. We'll read the text for you, and you can fix anything we misread.
              </p>
            </div>
            {photoError && <Alert tone="bad" onDismiss={() => setPhotoError(null)}>{photoError}</Alert>}
            <PhotoSlot
              large
              title="Ingredient list"
              description="Take a photo, or upload one from your device."
              photo={photos.label}
              onSelect={(file) => selectPhoto("label", file)}
              onRemove={() => removePhoto("label")}
              busy={extraction.running}
              busyLabel={extraction.stage}
            />
            {photos.label && (
              <Button size="lg" icon="scan" className="btn-block" onClick={readLabel} disabled={extraction.running} loading={extraction.running}>
                Read the label
              </Button>
            )}
            {extractionProblem && (
              <Alert
                tone="bad"
                title={extractionProblem.title}
                action={
                  <div className="alert-buttons">
                    <Button size="sm" icon="refresh" onClick={readLabel} disabled={!photos.label || extraction.running}>
                      Try again
                    </Button>
                    <Button size="sm" variant="secondary" icon="edit" onClick={startManual}>Type ingredients instead</Button>
                  </div>
                }
              >
                {extractionProblem.advice}
                {extractionError.retryAfter ? ` You can try again in about ${extractionError.retryAfter} seconds.` : ""}
                {extractionProblem.details && (
                  <Disclosure summary="Details" className="error-details">
                    <p className="small muted">{extractionProblem.details}</p>
                  </Disclosure>
                )}
              </Alert>
            )}
            {showPackaging || photos.packaging ? (
              <PhotoSlot
                title="Front of the pack (optional)"
                description="Helps us check claims like “natural” and the recycling symbols."
                photo={photos.packaging}
                onSelect={(file) => selectPhoto("packaging", file)}
                onRemove={() => {
                  removePhoto("packaging");
                  setShowPackaging(false);
                }}
              />
            ) : (
              <button type="button" className="add-link" onClick={() => setShowPackaging(true)}>
                <Icon name="plus" size={16} />
                <span>
                  Add a photo of the front of the pack <span className="muted">(optional)</span>
                </span>
              </button>
            )}
            <ul className="photo-tips">
              <li><Icon name="check" size={14} /> Hold the phone straight</li>
              <li><Icon name="check" size={14} /> Avoid glare</li>
              <li><Icon name="check" size={14} /> Include the whole list</li>
            </ul>
          </section>

          <section className="card scan-alt" aria-labelledby="alt-title">
            <div>
              <h2 id="alt-title" className="card-title">No photo?</h2>
              <p className="muted small">Type the ingredients yourself, or look the product up by its barcode.</p>
            </div>
            <div className="scan-alt-actions">
              <Button variant="secondary" icon="edit" onClick={startManual} disabled={extraction.running}>
                Type ingredients instead
              </Button>
              <Button variant="secondary" icon="barcode" onClick={() => setShowBarcode((value) => !value)} aria-expanded={showBarcode}>
                Find by barcode
              </Button>
            </div>
            {showBarcode && (
              <div className="barcode-panel">
                <div>
                  <span className="field-label">What kind of product is it?</span>
                  <ChoiceChips options={CATEGORIES} value={category} onChange={setCategory} name="Product type for barcode lookup" />
                </div>
                <Field label="Barcode number" htmlFor="scan-barcode" hint="The digits under the barcode. Looked up in Open Food Facts / Open Beauty Facts.">
                  <div className="input-row">
                    <input id="scan-barcode" className="input" inputMode="numeric" value={barcode} onChange={(e) => setBarcode(e.target.value)} placeholder="e.g. 3017624010701" />
                    <Button variant="secondary" icon="search" onClick={lookupBarcode} loading={lookup.status === "loading"} disabled={!barcode.trim()}>
                      Look up
                    </Button>
                  </div>
                </Field>
                {lookup.status === "error" && <Alert tone="warn">{lookup.error}</Alert>}
                {lookup.product && (
                  <div className="db-card">
                    <div className="db-card-head">
                      <Badge tone="good" icon="shield-check">Found in a product database</Badge>
                      <a href={lookup.product.sourceUrl} target="_blank" rel="noreferrer" className="text-link small">
                        {lookup.product.sourceName} <Icon name="external-link" size={13} />
                      </a>
                    </div>
                    <strong>{lookup.product.name}</strong>
                    {lookup.product.brand && <span className="muted small">{lookup.product.brand}</span>}
                    {lookup.product.ingredientsText ? (
                      <Button size="sm" variant="secondary" onClick={useDatabaseRecord}>Use these ingredients</Button>
                    ) : (
                      <span className="muted small">This record has no ingredient list. Scan the label instead.</span>
                    )}
                  </div>
                )}
              </div>
            )}
          </section>

          <p className="fine-print scan-privacy">
            <Icon name="lock" size={14} /> Your photo is read on our server. Only if the text is hard to read does an AI
            reader look at it.
          </p>
        </div>
      )}

      {step === 1 && (
        <div className="scan-review">
          <aside className="review-photos" aria-label="Your photos">
            {hasPhotos && textSource !== "manual" && textSource !== "database" ? (
              <>
                <p className="review-photos-hint">Compare with your photo</p>
                <div className="review-photo-stack">
                  {[photos.label, photos.packaging].filter(Boolean).map((photo, index) => (
                    <img key={index} src={photo.preview} alt={index === 0 ? "Label photo" : "Packaging photo"} />
                  ))}
                </div>
              </>
            ) : (
              <div className="review-no-photo">
                <Icon name="file-text" size={24} />
                <span>Type or paste the ingredients exactly as they're printed on the pack.</span>
              </div>
            )}
          </aside>

          <section className="card review-form" aria-labelledby="review-title">
            <div className="card-head">
              <h2 id="review-title" className="card-title">Check what we read</h2>
              <Badge tone={sourceMeta.tone} icon={sourceMeta.icon}>{sourceMeta.label}</Badge>
            </div>
            <p className="muted small">
              We only analyse this text. Fix any misread words, but don't add anything that isn't on the label.
            </p>

            {quality != null && (
              <div className="confidence" title={`Text reader confidence: ${Math.round(quality)}%`}>
                <span>Photo reading</span>
                <span className={`meter meter-${qualityTone}`}>
                  <span style={{ width: `${Math.max(4, Math.min(100, quality))}%` }} />
                </span>
                <strong>{qualityLabel} · {Math.round(quality)}%</strong>
              </div>
            )}
            {labelResult?.method === "vision" && (
              <Alert tone="warn" title={`Our text reader couldn't read this photo (${OCR_STATUS[labelResult.ocr?.status] ?? "it failed"}), so our AI reader did`}>
                AI reading can make mistakes or skip a line. Please compare each line with your photo.
              </Alert>
            )}
            {labelResult?.qualityNotes?.filter((note) => !note.startsWith("OCR could not") && !note.startsWith("Some words may be misread")).map((note) => (
              <Alert key={note} tone="info">{note}</Alert>
            ))}
            {extraction.packagingError && <Alert tone="warn" title="We couldn't read the front-of-pack photo">{extraction.packagingError}</Alert>}
            {visionRetry.error && <Alert tone="bad" onDismiss={() => setVisionRetry({ loading: false, error: null })}>{visionRetry.error}</Alert>}

            {warnings.filter((w) => w.id !== "empty").map((warning) => (
              <Alert key={warning.id} tone={warning.level === "block" ? "bad" : warning.level === "warn" ? "warn" : "info"}>
                {warning.message}
              </Alert>
            ))}

            <div className="review-block">
              <div>
                <span className="field-label">What kind of product is it?</span>
                <ChoiceChips
                  options={CATEGORIES}
                  value={category}
                  onChange={(value) => {
                    setCategory(value);
                    setCategoryGuessed(false);
                  }}
                  name="Product type"
                />
                {categoryGuessed && (
                  <span className="field-hint guess-hint">
                    <Icon name="sparkles" size={13} /> We picked this from the label. Change it if it's wrong.
                  </span>
                )}
              </div>
              <div>
                <span className="field-label">Who will use it?</span>
                <ChoiceChips options={AUDIENCES} value={audience} onChange={setAudience} name="Who will use it" />
              </div>
            </div>

            <Field label="Product name" htmlFor="rv-name" optional>
              <input id="rv-name" className="input" value={productName} maxLength={150} onChange={(e) => setProductName(e.target.value)} placeholder="As shown on the pack" />
            </Field>
            <Field
              label="Ingredients"
              htmlFor="rv-ingredients"
              hint={fields.ingredients.trim() ? `${countIngredients(fields.ingredients)} ingredients found` : "Paste or type the ingredient list."}
            >
              <textarea
                id="rv-ingredients"
                className="input ingredients-input"
                rows={6}
                maxLength={8000}
                value={fields.ingredients}
                onChange={(e) => {
                  setField("ingredients")(e.target.value);
                  setAcknowledged(false);
                }}
                placeholder="Ingredients: water, glycerin, …"
              />
            </Field>

            <Disclosure
              className="more-fields"
              summary={
                <>
                  More from the label
                  <span className="more-fields-count">
                    {filledExtras > 0 ? `${filledExtras} filled in from your photo` : "optional"}
                  </span>
                </>
              }
            >
              <div className="form-grid">
                <Field label="Allergy information" htmlFor="rv-allergens" hint="“Contains” or “May contain” lines.">
                  <textarea id="rv-allergens" className="input" rows={2} maxLength={2000} value={fields.allergens} onChange={(e) => setField("allergens")(e.target.value)} />
                </Field>
                <Field label="Warnings" htmlFor="rv-warnings">
                  <textarea id="rv-warnings" className="input" rows={2} maxLength={3000} value={fields.warnings} onChange={(e) => setField("warnings")(e.target.value)} />
                </Field>
                <Field label="Nutrition" htmlFor="rv-nutrition">
                  <textarea id="rv-nutrition" className="input" rows={3} maxLength={4000} value={fields.nutrition} onChange={(e) => setField("nutrition")(e.target.value)} />
                </Field>
                <Field label="Made by" htmlFor="rv-manufacturer">
                  <textarea id="rv-manufacturer" className="input" rows={3} maxLength={2000} value={fields.manufacturer} onChange={(e) => setField("manufacturer")(e.target.value)} />
                </Field>
              </div>
              <Field label="Other text on the pack" htmlFor="rv-other" hint="Claims, directions, recycling marks (e.g. “PET 1”).">
                <textarea id="rv-other" className="input" rows={3} maxLength={6000} value={fields.other} onChange={(e) => setField("other")(e.target.value)} />
              </Field>
            </Disclosure>

            {labelResult?.visionRetryAvailable && labelResult.method === "ocr" && (
              <div className="review-tools">
                <Button size="sm" variant="ghost" icon="sparkles" onClick={askAiToRead} loading={visionRetry.loading}>
                  Text looks wrong? Let our AI reader try
                </Button>
              </div>
            )}

            {needsAck && (
              <label className="ack">
                <input type="checkbox" checked={acknowledged} onChange={(e) => setAcknowledged(e.target.checked)} />
                <span>I've compared this text with the label and it's correct as written.</span>
              </label>
            )}
            {waitSeconds > 0 && (
              <Alert tone="info" title="One analysis per minute">
                You can start your next analysis in {waitSeconds} second{waitSeconds === 1 ? "" : "s"}. Your text is kept.
              </Alert>
            )}

            <div className="review-actions">
              <Button variant="ghost" icon="arrow-left" onClick={() => setStep(0)}>
                Back
              </Button>
              <Button size="lg" iconRight="arrow-right" onClick={analyze} disabled={!canAnalyze}>
                {waitSeconds > 0 ? `Analyse in ${waitSeconds}s` : "Analyse product"}
              </Button>
            </div>
          </section>
        </div>
      )}

      {step === 2 && (
        <section className="card analyzing" aria-live="polite">
          {analysis.status === "error" ? (
            <>
              <ErrorState
                error={analysis.error}
                onRetry={analyze}
                title={analysis.error?.code === "ANALYSIS_RATE_LIMITED" ? "Please wait a moment" : "The analysis didn't complete"}
              />
              <div className="center">
                <Button variant="ghost" icon="edit" onClick={() => { setAnalysis({ status: "idle", error: null }); setStep(1); }}>
                  Edit the text
                </Button>
              </div>
            </>
          ) : (
            <>
              <div className="analyzing-head">
                <span className="pulse-ring">
                  <Icon name="sparkles" size={26} />
                </span>
                <div>
                  <h2>Analysing your product</h2>
                  <p className="muted">
                    Checking the ingredients against your profile, looking at the claims and packaging, then
                    double-checking the answer. This usually takes 10–30 seconds.
                  </p>
                </div>
              </div>
              <div className="loading-bar" aria-hidden="true">
                <span />
              </div>
              <div className="analyzing-skeleton" aria-hidden="true">
                <Skeleton height={86} radius={16} />
                <div className="grid-2">
                  <Skeleton height={120} radius={16} />
                  <Skeleton height={120} radius={16} />
                </div>
                <Skeleton height={60} radius={16} />
              </div>
              <div className="center">
                <Button variant="ghost" onClick={() => abortRef.current?.abort()}>
                  Cancel
                </Button>
              </div>
            </>
          )}
        </section>
      )}
    </div>
  );
}
