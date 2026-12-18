import { useEffect, useMemo, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import Icon from "../Components/Icon";
import { Alert, Badge, Button, ChoiceChips, ErrorState, Field, Skeleton, Spinner } from "../Components/ui";
import { AUDIENCES, CATEGORIES } from "../lib/format";
import { loadImage, prepareUpload, validateImageFile } from "../lib/image";
import { assessText, countIngredients } from "../lib/labelText";
import { extractionApi, productApi, scanApi } from "../Service/api";

const STEPS = ["Add photo", "Check text", "Analyse"];
const SOURCE_LABELS = {
  ocr: { label: "Read by OCR", icon: "scan" },
  vision: { label: "Read by AI image reader", icon: "sparkles" },
  database: { label: "Product database", icon: "shield-check" },
  manual: { label: "Typed by you", icon: "edit" },
};
const OCR_STATUS = {
  LOW_CONFIDENCE: "low confidence",
  INSUFFICIENT_TEXT: "too little text",
  GARBLED: "garbled text",
  NO_TEXT: "no text found",
  FAILED: "OCR error",
  UNAVAILABLE: "OCR unavailable",
};
const EMPTY_FIELDS = { ingredients: "", nutrition: "", allergens: "", warnings: "", manufacturer: "", other: "" };
const EXTRACTION_ERROR_TITLES = {
  EXTRACTION_FAILED: "We couldn't read this label",
  VISION_UNAVAILABLE: "The AI image reader is busy",
  AI_RATE_LIMITED: "The AI image reader is busy",
  AI_UNAVAILABLE: "The AI image reader is busy",
  EXTRACTION_RATE_LIMITED: "Too many uploads",
};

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
  };

  /** Uploads the photo(s). The server runs OCR first and uses an AI image reader only if OCR fails. */
  const readLabel = async () => {
    if (!photos.label) return;
    setExtraction({ running: true, stage: "Uploading and reading the label with OCR…", error: null, retryAfter: null, label: null, packaging: null });
    const hint = setTimeout(
      () => setExtraction((current) => (current.running ? { ...current, stage: "Still reading… if OCR can't read it clearly, an AI image reader will try." } : current)),
      9000,
    );
    try {
      const labelData = await extractionApi.extract(await prepareUpload(photos.label.file, photos.label.image), "label");
      let packagingData = null;
      let packagingError = null;
      if (photos.packaging) {
        setExtraction((current) => ({ ...current, stage: "Reading the packaging photo…" }));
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
    setExtraction((current) => ({ ...current, label: null, packaging: null }));
    setAcknowledged(false);
    setStep(1);
  };

  const startManual = () => {
    setTextSource("manual");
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
  const sourceMeta = SOURCE_LABELS[textSource] ?? SOURCE_LABELS.manual;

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
        <div className="scan-capture">
          <section className="card capture-photos" aria-labelledby="photos-title">
            <h2 id="photos-title" className="card-title">Photos</h2>
            {photoError && <Alert tone="bad" onDismiss={() => setPhotoError(null)}>{photoError}</Alert>}
            <PhotoSlot
              large
              title="Ingredient label"
              description="A sharp, well-lit photo of the ingredient list, filling the frame."
              photo={photos.label}
              onSelect={(file) => selectPhoto("label", file)}
              onRemove={() => removePhoto("label")}
              busy={extraction.running}
              busyLabel={extraction.stage}
            />
            <PhotoSlot
              title="Front or packaging (optional)"
              description="Helps check marketing claims and recycling symbols."
              photo={photos.packaging}
              onSelect={(file) => selectPhoto("packaging", file)}
              onRemove={() => removePhoto("packaging")}
            />
            {extractionError && (
              <Alert
                tone="bad"
                title={EXTRACTION_ERROR_TITLES[extractionError.code] ?? "Upload failed"}
                action={
                  <div className="alert-buttons">
                    <Button size="sm" variant="secondary" icon="edit" onClick={startManual}>Type ingredients instead</Button>
                  </div>
                }
              >
                {extractionError.message}
                {extractionError.retryAfter ? ` (You can try again in about ${extractionError.retryAfter} s.)` : ""}
              </Alert>
            )}
            <ul className="photo-tips">
              <li><Icon name="check" size={14} /> Hold the camera parallel to the label</li>
              <li><Icon name="check" size={14} /> Avoid glare on shiny packaging</li>
              <li><Icon name="check" size={14} /> Capture the whole ingredient list</li>
            </ul>
            <p className="fine-print">
              <Icon name="lock" size={14} /> Photos are read on our server with OCR. An AI image reader only sees a photo
              if OCR can't read it.
            </p>
          </section>

          <section className="card capture-details" aria-labelledby="details-title">
            <h2 id="details-title" className="card-title">About the product</h2>
            <div className="stack-lg">
              <div>
                <span className="field-label">Product type</span>
                <ChoiceChips options={CATEGORIES} value={category} onChange={setCategory} name="Product type" />
              </div>
              <div>
                <span className="field-label">Who will use it?</span>
                <ChoiceChips options={AUDIENCES} value={audience} onChange={setAudience} name="Who will use it" />
              </div>
              <Field label="Barcode" htmlFor="scan-barcode" optional hint="Look up verified data in Open Food Facts / Open Beauty Facts.">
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
                    <Badge tone="good" icon="shield-check">Verified record</Badge>
                    <a href={lookup.product.sourceUrl} target="_blank" rel="noreferrer" className="text-link small">
                      {lookup.product.sourceName} <Icon name="external-link" size={13} />
                    </a>
                  </div>
                  <strong>{lookup.product.name}</strong>
                  {lookup.product.brand && <span className="muted small">{lookup.product.brand}</span>}
                  {lookup.product.ingredientsText ? (
                    <Button size="sm" variant="secondary" onClick={useDatabaseRecord}>Use these ingredients</Button>
                  ) : (
                    <span className="muted small">No ingredient list in the database. Scan the label instead.</span>
                  )}
                </div>
              )}
            </div>
          </section>

          <div className="capture-actions">
            <Button size="lg" icon="scan" onClick={readLabel} disabled={!photos.label || extraction.running} loading={extraction.running}>
              Read label text
            </Button>
            <Button size="lg" variant="ghost" icon="edit" onClick={startManual} disabled={extraction.running}>
              Type ingredients instead
            </Button>
          </div>
        </div>
      )}

      {step === 1 && (
        <div className="scan-review">
          <aside className="review-photos" aria-label="Your photos">
            {hasPhotos && textSource !== "manual" && textSource !== "database" ? (
              <div className="review-photo-stack">
                {[photos.label, photos.packaging].filter(Boolean).map((photo, index) => (
                  <img key={index} src={photo.preview} alt={index === 0 ? "Label photo" : "Packaging photo"} />
                ))}
              </div>
            ) : (
              <div className="review-no-photo">
                <Icon name="file-text" size={24} />
                <span>Type or paste the label text exactly as printed.</span>
              </div>
            )}
          </aside>

          <section className="card review-form" aria-labelledby="review-title">
            <div className="card-head">
              <h2 id="review-title" className="card-title">Check the text</h2>
              <Badge tone={textSource === "vision" ? "warn" : "info"} icon={sourceMeta.icon}>{sourceMeta.label}</Badge>
            </div>
            <p className="muted small">
              The analysis uses only this text. Fix any misread words; don't add anything that isn't on the label.
            </p>

            {labelResult?.method === "ocr" && labelResult.ocr?.confidence != null && (
              <div className="confidence">
                <span>OCR confidence</span>
                <span className={`meter meter-${labelResult.ocr.confidence >= 80 ? "good" : labelResult.ocr.confidence >= 65 ? "warn" : "bad"}`}>
                  <span style={{ width: `${Math.max(4, Math.min(100, labelResult.ocr.confidence))}%` }} />
                </span>
                <strong>{Math.round(labelResult.ocr.confidence)}%</strong>
              </div>
            )}
            {labelResult?.method === "vision" && (
              <Alert tone="warn" title={`OCR couldn't read this photo (${OCR_STATUS[labelResult.ocr?.status] ?? "failed"}), so an AI image reader was used`}>
                AI transcriptions can contain reading errors. Compare every line with the label before continuing.
              </Alert>
            )}
            {labelResult?.qualityNotes?.filter((note) => labelResult.method !== "vision" || !note.startsWith("OCR could not")).map((note) => (
              <Alert key={note} tone="info">{note}</Alert>
            ))}
            {extraction.packagingError && <Alert tone="warn" title="The packaging photo couldn't be read">{extraction.packagingError}</Alert>}
            {visionRetry.error && <Alert tone="bad" onDismiss={() => setVisionRetry({ loading: false, error: null })}>{visionRetry.error}</Alert>}

            {warnings.filter((w) => w.id !== "empty" && w.id !== "confidence").map((warning) => (
              <Alert key={warning.id} tone={warning.level === "block" ? "bad" : warning.level === "warn" ? "warn" : "info"}>
                {warning.message}
              </Alert>
            ))}

            <div className="stack-lg">
              <Field label="Product name" htmlFor="rv-name" optional>
                <input id="rv-name" className="input" value={productName} maxLength={150} onChange={(e) => setProductName(e.target.value)} placeholder="As shown on the pack" />
              </Field>
              <Field
                label="Ingredients"
                htmlFor="rv-ingredients"
                hint={fields.ingredients.trim() ? `${countIngredients(fields.ingredients)} ingredients detected · ${fields.ingredients.length}/8000` : "Paste or type the ingredient list."}
              >
                <textarea
                  id="rv-ingredients"
                  className="input mono"
                  rows={7}
                  maxLength={8000}
                  value={fields.ingredients}
                  onChange={(e) => {
                    setField("ingredients")(e.target.value);
                    setAcknowledged(false);
                  }}
                  placeholder="Ingredients: water, glycerin, …"
                />
              </Field>
              <div className="form-grid">
                <Field label="Allergy information" htmlFor="rv-allergens" optional hint="e.g. Contains / May contain statements.">
                  <textarea id="rv-allergens" className="input" rows={2} maxLength={2000} value={fields.allergens} onChange={(e) => setField("allergens")(e.target.value)} />
                </Field>
                <Field label="Warnings" htmlFor="rv-warnings" optional>
                  <textarea id="rv-warnings" className="input" rows={2} maxLength={3000} value={fields.warnings} onChange={(e) => setField("warnings")(e.target.value)} />
                </Field>
                <Field label="Nutrition information" htmlFor="rv-nutrition" optional>
                  <textarea id="rv-nutrition" className="input mono" rows={3} maxLength={4000} value={fields.nutrition} onChange={(e) => setField("nutrition")(e.target.value)} />
                </Field>
                <Field label="Manufacturer" htmlFor="rv-manufacturer" optional>
                  <textarea id="rv-manufacturer" className="input" rows={3} maxLength={2000} value={fields.manufacturer} onChange={(e) => setField("manufacturer")(e.target.value)} />
                </Field>
              </div>
              <Field label="Other label text" htmlFor="rv-other" optional hint="Claims, directions, recycling markings (e.g. “PET 1”).">
                <textarea id="rv-other" className="input" rows={3} maxLength={6000} value={fields.other} onChange={(e) => setField("other")(e.target.value)} />
              </Field>

              {labelResult?.visionRetryAvailable && labelResult.method === "ocr" && (
                <div className="review-tools">
                  <Button size="sm" variant="secondary" icon="sparkles" onClick={askAiToRead} loading={visionRetry.loading}>
                    Text looks wrong? Ask the AI image reader
                  </Button>
                </div>
              )}

              {needsAck && (
                <label className="ack">
                  <input type="checkbox" checked={acknowledged} onChange={(e) => setAcknowledged(e.target.checked)} />
                  <span>I've compared this text with the label and it is correct as written.</span>
                </label>
              )}
              {waitSeconds > 0 && (
                <Alert tone="info" title="One analysis per minute">
                  You can start your next analysis in {waitSeconds} second{waitSeconds === 1 ? "" : "s"}. Your text is kept.
                </Alert>
              )}
            </div>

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
                    Comparing the label text with your profile, checking claims and packaging, then validating the AI's
                    answer. This usually takes 10–30 seconds.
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
