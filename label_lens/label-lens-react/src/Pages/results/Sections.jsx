import { useEffect, useState } from "react";
import Icon from "../../Components/Icon";
import { Alert, Badge, Button, Disclosure, EmptyState, ErrorState, SectionHeader, Skeleton } from "../../Components/ui";
import {
  CLAIM_ASSESSMENT,
  CONFLICT_TYPES,
  DEPENDS_ON,
  EVIDENCE_LEVEL,
  RECYCLABILITY,
  SOURCES,
  SUITABILITY,
} from "../../lib/format";
import { scanApi } from "../../Service/api";

function Detail({ label, children }) {
  if (!children) return null;
  return (
    <div className="detail">
      <dt>{label}</dt>
      <dd>{children}</dd>
    </div>
  );
}

function List({ items, icon = "check", tone }) {
  if (!items?.length) return null;
  return (
    <ul className={`icon-list ${tone ? `tone-${tone}` : ""}`}>
      {items.map((item, index) => (
        <li key={index}>
          <Icon name={icon} size={16} />
          <span>{item}</span>
        </li>
      ))}
    </ul>
  );
}

/* ------------------------------------------------------------------ suitability */

export function SuitabilitySection({ analysis, profileFieldsUsed }) {
  const s = analysis.userSuitability;
  const meta = SUITABILITY[s.status] ?? SUITABILITY.insufficient_information;
  return (
    <section className="result-section" aria-labelledby="sec-suitability" id="suitability">
      <SectionHeader icon="target" title="Is it right for you?" id="sec-suitability" subtitle="Compared with the preferences in your profile." action={<Badge tone="neutral" icon="sparkles">AI + Label Lens checks</Badge>} />
      <div className={`verdict verdict-${meta.tone}`}>
        <span className="verdict-icon">
          <Icon name={meta.icon} size={28} />
        </span>
        <div>
          <span className="verdict-label">{meta.long}</span>
          <h3>{s.headline || meta.label}</h3>
          <p>{s.summary}</p>
        </div>
      </div>

      {s.adjustments?.length > 0 && (
        <Alert tone="info" title="Checked by Label Lens">
          {s.adjustments.join(" ")}
        </Alert>
      )}

      {s.conflicts?.length > 0 && (
        <div className="subsection">
          <h4>Conflicts with your profile</h4>
          <ul className="conflict-list">
            {s.conflicts.map((conflict, index) => (
              <li key={index} className="conflict">
                <div className="conflict-head">
                  <strong>{conflict.ingredient || conflict.profileItem}</strong>
                  <Badge tone={["allergy", "sensitivity"].includes(conflict.type) ? "bad" : "warn"}>
                    {CONFLICT_TYPES[conflict.type] ?? "Conflict"}
                  </Badge>
                  {conflict.source === "label_lens_check" && (
                    <Badge tone="info" icon="shield-check">Text match</Badge>
                  )}
                </div>
                <p>{conflict.explanation}</p>
                {conflict.profileItem && <span className="muted small">Your profile: {conflict.profileItem}</span>}
              </li>
            ))}
          </ul>
        </div>
      )}

      <div className="grid-2">
        {s.matches?.length > 0 && (
          <div className="mini-card">
            <h4>What matches</h4>
            <List items={s.matches} icon="check-circle" tone="good" />
          </div>
        )}
        {s.concerns?.length > 0 && (
          <div className="mini-card">
            <h4>Things to consider</h4>
            <List items={s.concerns} icon="alert-triangle" tone="warn" />
          </div>
        )}
        {s.allergensPresent?.length > 0 && (
          <div className="mini-card">
            <h4>Reported allergens or sensitivities present</h4>
            <div className="chip-row">
              {s.allergensPresent.map((item) => (
                <Badge key={item} tone="bad">{item}</Badge>
              ))}
            </div>
          </div>
        )}
        {s.missingInformation?.length > 0 && (
          <div className="mini-card">
            <h4>Missing information</h4>
            <List items={s.missingInformation} icon="help-circle" tone="neutral" />
          </div>
        )}
      </div>

      <p className="fine-print">
        <Icon name="info" size={14} />{" "}
        {profileFieldsUsed?.length
          ? `Shared with the AI for this scan: ${profileFieldsUsed.join(", ")}.`
          : "No profile preferences were shared for this scan."}{" "}
        This is general information, not medical advice. Preference conflicts are not the same as safety risks.
      </p>
    </section>
  );
}

/* ------------------------------------------------------------------ ingredients */

function HarmfulCard({ item }) {
  const level = EVIDENCE_LEVEL[item.evidenceLevel] ?? EVIDENCE_LEVEL.limited;
  return (
    <article className="ing-card ing-bad">
      <div className="ing-head">
        <h4>{item.name}</h4>
        <div className="chip-row">
          <Badge tone={level.tone}>{level.label}</Badge>
          {item.allergyConflict && <Badge tone="bad" icon="alert-triangle">In your profile</Badge>}
        </div>
      </div>
      <p>{item.plainExplanation || item.reason}</p>
      <Disclosure summary="Why it's flagged">
        <dl className="details">
          <Detail label="Why it's flagged">{item.reason}</Detail>
          <Detail label="Potential concerns">{item.concerns}</Detail>
          <Detail label="Exposure & concentration">{item.exposureNotes}</Detail>
          <Detail label="Your profile">{item.allergyConflictNote}</Detail>
          <Detail label="Evidence">{item.evidence}</Detail>
        </dl>
      </Disclosure>
    </article>
  );
}

function GoodCard({ item }) {
  return (
    <article className="ing-card ing-good">
      <div className="ing-head">
        <h4>{item.name}</h4>
        <Badge tone="good">{item.purpose}</Badge>
      </div>
      <p>{item.plainExplanation || item.benefits}</p>
      <Disclosure summary="More about this ingredient">
        <dl className="details">
          <Detail label="Purpose">{item.purpose}</Detail>
          <Detail label="Recognised benefits">{item.benefits}</Detail>
          <Detail label="Why it's included">{item.whyIncluded}</Detail>
          <Detail label="Limitations">{item.limitations}</Detail>
        </dl>
      </Disclosure>
    </article>
  );
}

function ConcernCard({ item }) {
  return (
    <article className="ing-card ing-warn">
      <div className="ing-head">
        <h4>{item.name}</h4>
        <div className="chip-row">
          {item.dependsOn?.map((d) => (
            <Badge key={d} tone="info">{DEPENDS_ON[d] ?? d}</Badge>
          ))}
        </div>
      </div>
      <p>{item.plainExplanation || item.whyContextNeeded}</p>
      <Disclosure summary="What context is needed">
        <dl className="details">
          <Detail label="Why more context is needed">{item.whyContextNeeded}</Detail>
          <Detail label="Missing information">{item.missingInformation}</Detail>
        </dl>
      </Disclosure>
    </article>
  );
}

export function IngredientsSection({ analysis, ingredientsText }) {
  const groups = [
    {
      key: "harmful",
      title: "Potentially harmful",
      icon: "alert-triangle",
      tone: "bad",
      items: analysis.harmfulIngredients,
      empty: "No ingredients with an established or credible safety concern were identified.",
      Card: HarmfulCard,
    },
    {
      key: "concern",
      title: "Needs more context",
      icon: "help-circle",
      tone: "warn",
      items: analysis.ingredientsOfConcern,
      empty: "No ingredients needing extra context were identified.",
      Card: ConcernCard,
    },
    {
      key: "good",
      title: "Useful ingredients",
      icon: "thumbs-up",
      tone: "good",
      items: analysis.goodIngredients,
      empty: "No ingredients with a notable recognised benefit were identified.",
      Card: GoodCard,
    },
  ];
  return (
    <section className="result-section" aria-labelledby="sec-ingredients" id="ingredients">
      <SectionHeader icon="flask" title="Ingredients" id="sec-ingredients" subtitle="What stands out, in plain language. Tap a card for details." action={<Badge tone="neutral" icon="sparkles">AI interpretation</Badge>} />
      {groups.map((group) => (
        <div key={group.key} className="ing-group">
          <h3 className={`group-title tone-${group.tone}`}>
            <Icon name={group.icon} size={18} /> {group.title}
            <span className="count">{group.items.length}</span>
          </h3>
          {group.items.length === 0 ? (
            <p className="muted small group-empty">{group.empty}</p>
          ) : (
            <div className="ing-grid">
              {group.items.map((item, index) => (
                <group.Card key={`${item.name}-${index}`} item={item} />
              ))}
            </div>
          )}
        </div>
      ))}
      <Disclosure summary="Full ingredient list used for this analysis" className="full-list">
        <p className="mono small">{ingredientsText}</p>
      </Disclosure>
    </section>
  );
}

/* ------------------------------------------------------------------ claims */

export function ClaimsSection({ analysis }) {
  const claims = analysis.greenwashingAnalysis;
  return (
    <section className="result-section" aria-labelledby="sec-claims" id="claims">
      <SectionHeader icon="search" title="Marketing claims" id="sec-claims" subtitle="Claims on the pack compared with the label's own information." action={<Badge tone="neutral" icon="sparkles">AI interpretation</Badge>} />
      {claims.length === 0 ? (
        <EmptyState icon="tag" title="No marketing claims found">
          No claims were found in the label text or photos provided. Claims elsewhere on the pack weren't checked.
        </EmptyState>
      ) : (
        <ul className="claim-list">
          {claims.map((claim, index) => {
            const meta = CLAIM_ASSESSMENT[claim.assessment] ?? CLAIM_ASSESSMENT.unverifiable;
            return (
              <li key={index} className={`claim claim-${meta.tone}`}>
                <div className="claim-head">
                  <q>{claim.claim}</q>
                  <Badge tone={meta.tone} icon={meta.icon}>{meta.label}</Badge>
                </div>
                <p>{claim.explanation}</p>
                {claim.evidenceNeeded && (
                  <p className="small muted">
                    <strong>Evidence that would confirm it:</strong> {claim.evidenceNeeded}
                  </p>
                )}
                <span className="claim-source">Found in: {SOURCES[claim.source] ?? claim.source}</span>
              </li>
            );
          })}
        </ul>
      )}
      <p className="fine-print">
        <Icon name="info" size={14} /> “Natural” doesn't automatically mean safer, and “synthetic” doesn't mean harmful.
        An unverifiable claim isn't necessarily false; the label just doesn't prove it.
      </p>
    </section>
  );
}

/* ------------------------------------------------------------------ packaging */

const MATERIAL_ICON = (material = "") => {
  const m = material.toLowerCase();
  if (/glass/.test(m)) return "droplet";
  if (/paper|card|carton|board/.test(m)) return "file-text";
  if (/metal|alumin|steel|tin|can/.test(m)) return "layers";
  return "package";
};

export function PackagingSection({ analysis }) {
  const p = analysis.packagingDisposal;
  return (
    <section className="result-section" aria-labelledby="sec-packaging" id="packaging">
      <SectionHeader icon="recycle" tone="good" title="Packaging disposal guide" id="sec-packaging" subtitle="Based only on materials stated on the label or in a product database." action={<Badge tone="neutral" icon="sparkles">AI interpretation</Badge>} />
      {!p.identified ? (
        <div className="packaging-unknown">
          <Alert tone="info" title="More information needed">
            {p.technicalRecyclability}
          </Alert>
          <div className="mini-card">
            <h4>What would help</h4>
            <List items={p.moreInfoNeeded} icon="camera" tone="neutral" />
          </div>
          {p.steps?.length > 0 && (
            <div className="mini-card">
              <h4>General steps</h4>
              <ol className="steps-list">
                {p.steps.map((stepText, index) => (
                  <li key={index}>{stepText}</li>
                ))}
              </ol>
            </div>
          )}
        </div>
      ) : (
        <>
          <div className="material-grid">
            {p.components.map((component, index) => {
              const recyclability = RECYCLABILITY[component.recyclability] ?? RECYCLABILITY.unknown;
              return (
                <article key={index} className="material-card">
                  <span className="material-icon">
                    <Icon name={MATERIAL_ICON(component.material)} size={22} />
                    {component.plasticCode && <span className="resin">{component.plasticCode}</span>}
                  </span>
                  <div>
                    <span className="muted small">{component.component}</span>
                    <h4>{component.material}</h4>
                    <Badge tone={recyclability.tone}>{recyclability.label}</Badge>
                    <p className="evidence-quote">
                      <Icon name="file-text" size={13} /> {component.evidence}
                      <span> · {SOURCES[component.evidenceSource] ?? component.evidenceSource}</span>
                    </p>
                  </div>
                </article>
              );
            })}
          </div>

          {p.steps?.length > 0 && (
            <div className="mini-card">
              <h4>How to dispose of it</h4>
              <ol className="steps-list">
                {p.steps.map((stepText, index) => (
                  <li key={index}>{stepText}</li>
                ))}
              </ol>
            </div>
          )}

          <div className="grid-2">
            <div className="mini-card">
              <h4><Icon name="recycle" size={16} /> Technically recyclable?</h4>
              <p>{p.technicalRecyclability}</p>
            </div>
            <div className="mini-card">
              <h4><Icon name="globe" size={16} /> Accepted where you live?</h4>
              <p>{p.localAcceptance}</p>
            </div>
          </div>
          {p.recyclingSymbols?.length > 0 && (
            <div className="mini-card">
              <h4>Symbols explained</h4>
              <dl className="symbols">
                {p.recyclingSymbols.map((symbol, index) => (
                  <div key={index}>
                    <dt>{symbol.symbol}</dt>
                    <dd>{symbol.meaning}</dd>
                  </div>
                ))}
              </dl>
            </div>
          )}
          {p.specialDisposal && <Alert tone="warn" title="Special disposal">{p.specialDisposal}</Alert>}
          {p.moreInfoNeeded?.length > 0 && (
            <p className="fine-print">
              <Icon name="info" size={14} /> Still unknown: {p.moreInfoNeeded.join("; ")}
            </p>
          )}
        </>
      )}
    </section>
  );
}

/* ------------------------------------------------------------------ alternatives */

export function AlternativesSection({ scanId, initial }) {
  const [state, setState] = useState({ loading: !initial, error: null, data: initial });
  const [request, setRequest] = useState(initial ? null : { refresh: false, attempt: 0 });

  useEffect(() => {
    if (!request) return undefined;
    let active = true;
    scanApi.alternatives(scanId, request.refresh).then(
      (data) => active && setState({ loading: false, error: null, data }),
      (error) => active && setState((current) => ({ ...current, loading: false, error })),
    );
    return () => {
      active = false;
    };
  }, [scanId, request]);

  const load = (refresh = false) => {
    setState((current) => ({ ...current, loading: true, error: null }));
    setRequest((current) => ({ refresh, attempt: (current?.attempt ?? 0) + 1 }));
  };

  const data = state.data;
  return (
    <section className="result-section" aria-labelledby="sec-alternatives" id="alternatives">
      <SectionHeader
        icon="shield-check"
        title="Verified alternatives"
        id="sec-alternatives"
        subtitle="Products from an open product database that may suit your preferences better."
        action={
          data && !state.loading ? (
            <Button size="sm" variant="ghost" icon="refresh" onClick={() => load(true)}>
              Refresh
            </Button>
          ) : null
        }
      />
      {state.loading ? (
        <div className="alt-grid" aria-busy="true" aria-label="Searching product database">
          {[0, 1, 2].map((i) => (
            <div key={i} className="alt-card">
              <Skeleton height={18} width="70%" />
              <Skeleton height={12} width="40%" />
              <Skeleton height={60} />
            </div>
          ))}
        </div>
      ) : state.error ? (
        <ErrorState error={state.error} onRetry={() => load(false)} title="Couldn't search for alternatives" />
      ) : data?.status === "found" ? (
        <>
          {data.criteria?.length > 0 && (
            <div className="criteria">
              <span className="muted small">Matched on:</span>
              {data.criteria.map((criterion) => (
                <Badge key={criterion} tone="neutral">{criterion}</Badge>
              ))}
            </div>
          )}
          <div className="alt-grid">
            {data.products.map((product) => (
              <article key={product.code} className="alt-card">
                <div className="alt-head">
                  {product.imageUrl ? <img src={product.imageUrl} alt="" className="alt-img" loading="lazy" /> : <span className="alt-img placeholder"><Icon name="package" size={20} /></span>}
                  <div>
                    <h4>{product.name}</h4>
                    {product.brand && <span className="muted small">{product.brand}</span>}
                  </div>
                </div>
                {product.labels?.length > 0 && (
                  <div className="chip-row">
                    {product.labels.slice(0, 4).map((label) => (
                      <Badge key={label} tone="good">{label}</Badge>
                    ))}
                  </div>
                )}
                <div>
                  <h5>Why it may be a better match</h5>
                  <List items={product.whyBetterMatch} icon="check" tone="good" />
                </div>
                <Disclosure summary="Differences & ingredients">
                  <List items={product.differences} icon="layers" tone="neutral" />
                  <p className="mono small ing-text">{product.ingredientsText}</p>
                  <List items={product.cautions} icon="info" tone="warn" />
                </Disclosure>
                <a href={product.sourceUrl} target="_blank" rel="noreferrer" className="source-link">
                  <Icon name="external-link" size={14} /> Source: {product.sourceName}
                </a>
              </article>
            ))}
          </div>
        </>
      ) : (
        <EmptyState icon={data?.status === "unavailable" ? "globe" : "search"} title={data?.status === "unsupported_category" ? "Not available for this product type" : data?.status === "unavailable" ? "Product database unavailable" : "No verified alternatives found"}>
          {data?.message}
        </EmptyState>
      )}
      {data?.disclaimers?.length > 0 && (
        <p className="fine-print">
          <Icon name="info" size={14} /> {data.disclaimers.join(" ")}
        </p>
      )}
    </section>
  );
}


/* ------------------------------------------------------------------ verbatim label information */

const SOURCE_TEXT = {
  ocr: "Read from your photo by OCR and checked by you",
  vision: "Read from your photo by an AI image reader (OCR could not read it) and checked by you",
  manual: "Typed by you",
  database: "From a product database record, checked by you",
  legacy: "Saved by an earlier version of Label Lens",
};

export function LabelInfoSection({ scan }) {
  const info = scan.labelInformation ?? {};
  const rows = [
    ["Ingredients", info.ingredients, "mono"],
    ["Allergy information", info.allergens],
    ["Warnings", info.warnings],
    ["Nutrition", info.nutrition, "pre mono"],
    ["Manufacturer", info.manufacturer, "pre"],
    ["Other label text", info.other, "pre"],
  ].filter(([, value]) => value && value.trim());
  return (
    <section className="result-section" aria-labelledby="sec-label" id="label">
      <SectionHeader
        icon="file-text"
        tone="neutral"
        title="From the label"
        id="sec-label"
        subtitle={SOURCE_TEXT[info.source] ?? "Label text used for this analysis"}
        action={<Badge tone="good" icon="check-circle">Verified label text</Badge>}
      />
      <dl className="label-facts">
        {rows.map(([label, value, className]) => (
          <div key={label} className="label-fact">
            <dt>{label}</dt>
            <dd className={className ?? ""}>{value}</dd>
          </div>
        ))}
      </dl>
      <p className="fine-print">
        <Icon name="info" size={14} /> This is the text as it appears on the label. Everything marked “AI interpretation”
        below is generated from it and may contain mistakes.
      </p>
    </section>
  );
}

/* ------------------------------------------------------------------ evidence */

export function EvidenceSection({ scan }) {
  const a = scan.analysis;
  const c = a.confidenceAndEvidence;
  const level = { high: 3, medium: 2, low: 1 }[c.overallConfidence] ?? 1;
  const completeness = {
    complete: "Complete",
    possibly_incomplete: "Possibly incomplete",
    incomplete: "Incomplete",
    unknown: "Unknown",
  }[c.ingredientListCompleteness];
  const processing = scan.processing ?? {};
  const source = {
    ocr: "OCR, checked by you",
    vision: "AI image reader (OCR failed), checked by you",
    database: "Product database record",
    manual: "Typed by you",
  }[processing.extractionMethod ?? scan.textSource] ?? "Unknown";
  return (
    <section className="result-section" aria-labelledby="sec-evidence" id="evidence">
      <SectionHeader icon="file-text" tone="neutral" title="Evidence & limitations" id="sec-evidence" subtitle="How this analysis was produced and what it can't tell you." />
      <div className="evidence-grid">
        <div className="mini-card">
          <h4>Confidence</h4>
          <div className="bars" aria-label={`Confidence: ${c.overallConfidence}`}>
            {[1, 2, 3].map((i) => (
              <span key={i} className={i <= level ? `on level-${level}` : ""} />
            ))}
          </div>
          <span className="cap">{c.overallConfidence}</span>
        </div>
        <div className="mini-card">
          <h4>Ingredient list</h4>
          <strong>{completeness}</strong>
          <span className="muted small">{c.ingredientCount} ingredients</span>
        </div>
        <div className="mini-card">
          <h4>Text source</h4>
          <strong>{source}</strong>
          {scan.ocrConfidence != null && <span className="muted small">OCR confidence {scan.ocrConfidence}%</span>}
        </div>
        <div className="mini-card">
          <h4>Validation</h4>
          <strong>{c.removedUnverifiedItems === 0 ? "All items matched the label" : `${c.removedUnverifiedItems} unverified item(s) removed`}</strong>
          <span className="muted small">
            {processing.llmProvider ? `AI: ${processing.llmProvider}` : "AI"}
            {processing.llmModel || c.model ? ` · ${processing.llmModel || c.model}` : ""}
            {processing.llmFallbackUsed ? " · backup provider used" : ""}
          </span>
        </div>
      </div>
      {c.missingFields?.length > 0 && (
        <Alert tone="warn" title="Incomplete AI response">
          These sections were not provided: {c.missingFields.join(", ")}.
        </Alert>
      )}
      {a.limitations?.length > 0 && (
        <div className="mini-card">
          <h4>Limitations</h4>
          <List items={a.limitations} icon="info" tone="neutral" />
        </div>
      )}
      {c.basis?.length > 0 && (
        <div className="mini-card">
          <h4>Based on</h4>
          <List items={c.basis} icon="check" tone="neutral" />
          {c.notes && <p className="small muted">{c.notes}</p>}
        </div>
      )}

    </section>
  );
}
