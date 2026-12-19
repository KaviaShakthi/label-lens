import { useEffect, useState } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import Icon from "../Components/Icon";
import { Alert, Badge, Button, EmptyState, ErrorState, Skeleton, SkeletonCard } from "../Components/ui";
import { AUDIENCES, CONFLICT_TYPES, formatDate, SUITABILITY } from "../lib/format";
import { scanApi } from "../Service/api";
import {
  AlternativesSection,
  ClaimsSection,
  EvidenceSection,
  IngredientsSection,
  LabelInfoSection,
  PackagingSection,
  SuitabilitySection,
} from "./results/Sections";

const NAV = [
  ["suitability", "For you"],
  ["ingredients", "Ingredients"],
  ["alternatives", "Alternatives"],
  ["claims", "Claims"],
  ["packaging", "Disposal"],
  ["label", "Label text"],
  ["evidence", "How we checked"],
];

/** The two or three things that decided the verdict, shown at the top of the page. */
function mainReasons(suitability) {
  if (suitability.conflicts?.length) {
    return suitability.conflicts.slice(0, 3).map((conflict) => ({
      icon: "alert-triangle",
      tone: ["allergy", "sensitivity"].includes(conflict.type) ? "bad" : "warn",
      text: conflict.ingredient || conflict.profileItem,
      tag: CONFLICT_TYPES[conflict.type],
    }));
  }
  if (suitability.status === "suitable") {
    return (suitability.matches ?? []).slice(0, 2).map((text) => ({ icon: "check-circle", tone: "good", text }));
  }
  return (suitability.concerns ?? []).slice(0, 2).map((text) => ({ icon: "help-circle", tone: "warn", text }));
}

function isValidScan(scan) {
  const a = scan?.analysis;
  return Boolean(
    a &&
      typeof a.overallSummary === "string" &&
      Array.isArray(a.harmfulIngredients) &&
      Array.isArray(a.goodIngredients) &&
      Array.isArray(a.ingredientsOfConcern) &&
      Array.isArray(a.greenwashingAnalysis) &&
      a.userSuitability &&
      a.packagingDisposal &&
      a.confidenceAndEvidence,
  );
}

function ResultsSkeleton() {
  return (
    <div className="page results-page" aria-busy="true" aria-label="Loading analysis">
      <Skeleton height={14} width={120} />
      <Skeleton height={36} width="60%" />
      <div className="summary-card">
        <Skeleton height={120} width={120} radius={20} />
        <div className="stack">
          <Skeleton height={24} width="40%" />
          <Skeleton height={14} />
          <Skeleton height={14} width="80%" />
        </div>
      </div>
      <SkeletonCard lines={4} />
      <SkeletonCard lines={3} />
    </div>
  );
}

export default function Results() {
  const { id } = useParams();
  const location = useLocation();
  const navigate = useNavigate();
  const fromState = location.state?.scan;
  const [scan, setScan] = useState(fromState && String(fromState.id) === id ? fromState : null);
  const [error, setError] = useState(null);
  const [attempt, setAttempt] = useState(0);
  const [deleting, setDeleting] = useState(false);
  const needsFetch = !scan || String(scan.id) !== id;
  const loading = needsFetch && !error;

  useEffect(() => {
    if (!needsFetch) return undefined;
    let active = true;
    scanApi.get(id).then(
      (data) => active && setScan(data),
      (err) => active && setError(err),
    );
    return () => {
      active = false;
    };
  }, [id, needsFetch, attempt]);

  const load = () => {
    setError(null);
    setAttempt((value) => value + 1);
  };

  const remove = async () => {
    if (!window.confirm("Delete this scan from your history?")) return;
    setDeleting(true);
    try {
      await scanApi.remove(scan.id);
      navigate("/history", { replace: true });
    } catch (err) {
      setDeleting(false);
      window.alert(err.message);
    }
  };

  if (loading) return <ResultsSkeleton />;
  if (error) {
    return (
      <div className="page narrow">
        {error.status === 404 ? (
          <EmptyState icon="search" title="Scan not found" action={<Link className="btn btn-primary" to="/history">Back to history</Link>}>
            This scan doesn't exist or belongs to another account.
          </EmptyState>
        ) : (
          <ErrorState error={error} onRetry={load} title="Couldn't load this analysis" />
        )}
      </div>
    );
  }
  if (!isValidScan(scan)) {
    return (
      <div className="page narrow">
        <ErrorState error={{ message: "This analysis is incomplete and can't be displayed. Please scan the product again." }} title="Analysis unavailable" />
      </div>
    );
  }

  const a = scan.analysis;
  const status = SUITABILITY[a.userSuitability.status] ?? SUITABILITY.insufficient_information;
  const flaggedClaims = a.greenwashingAnalysis.filter((c) => ["potentially_misleading", "contradicted"].includes(c.assessment)).length;
  const audience = AUDIENCES.find((x) => x.value === scan.audience)?.label;
  const stats = [
    { label: "Potentially harmful", value: a.harmfulIngredients.length, tone: "bad", href: "#ingredients" },
    { label: "Depends on use", value: a.ingredientsOfConcern.length, tone: "warn", href: "#ingredients" },
    { label: "Good ingredients", value: a.goodIngredients.length, tone: "good", href: "#ingredients" },
    { label: "Claims to check", value: flaggedClaims, tone: flaggedClaims ? "warn" : "neutral", href: "#claims" },
  ];
  const reasons = mainReasons(a.userSuitability);

  return (
    <div className="page results-page">
      <div className="results-top">
        <Link to="/history" className="back-link">
          <Icon name="arrow-left" size={16} /> History
        </Link>
        <div className="results-top-actions">
          <Button size="sm" variant="ghost" icon="trash" onClick={remove} loading={deleting}>
            Delete
          </Button>
          <Link to="/scan" className="btn btn-secondary btn-sm">
            <Icon name="scan" size={16} /> New scan
          </Link>
        </div>
      </div>

      <header className="summary-card">
        <div className="summary-media">
          {scan.imageData ? <img src={scan.imageData} alt={`Label of ${scan.productName}`} /> : <Icon name="package" size={36} />}
        </div>
        <div className="summary-body">
          <div className="summary-meta">
            <span>{scan.categoryLabel}</span>
            {a.productType && a.productType.toLowerCase() !== (scan.categoryLabel ?? "").toLowerCase() && <span>· {a.productType}</span>}
            {audience && <span>· For: {audience}</span>}
            <span>· {formatDate(scan.scannedAt)}</span>
          </div>
          <h1>{scan.productName}</h1>
          <div className={`summary-verdict tone-${status.tone}`}>
            <Icon name={status.icon} size={20} />
            <strong>{status.long}</strong>
          </div>
          {reasons.length > 0 && (
            <ul className="summary-reasons" aria-label="Main reasons">
              {reasons.map((reason, index) => (
                <li key={index} className={`tone-${reason.tone}`}>
                  <Icon name={reason.icon} size={16} />
                  <span className="reason-text">
                    {reason.text}
                    {reason.tag && <Badge tone={reason.tone}>{reason.tag}</Badge>}
                  </span>
                </li>
              ))}
            </ul>
          )}
          <p className="summary-text">{a.overallSummary}</p>
          <div className="summary-stats">
            {stats.map((stat) => (
              <a key={stat.label} href={stat.href} className={`summary-stat tone-${stat.tone}`}>
                <strong>{stat.value}</strong>
                <span>{stat.label}</span>
              </a>
            ))}
          </div>
        </div>
      </header>

      {a.confidenceAndEvidence.overallConfidence === "low" && (
        <Alert tone="warn" title="Low-confidence analysis">
          The label text or the AI's answer was limited. See “How we checked” at the end before relying on this result.
        </Alert>
      )}

      <nav className="section-nav" aria-label="Analysis sections">
        {NAV.map(([anchor, label]) => (
          <a key={anchor} href={`#${anchor}`}>
            {label}
          </a>
        ))}
      </nav>

      <SuitabilitySection analysis={a} profileFieldsUsed={scan.profileFieldsUsed} />
      <IngredientsSection analysis={a} ingredientsText={scan.ingredientsText} />
      <AlternativesSection scanId={scan.id} initial={scan.alternatives} />
      <ClaimsSection analysis={a} />
      <PackagingSection analysis={a} />
      <LabelInfoSection scan={scan} />
      <EvidenceSection scan={scan} />

      <div className="results-footer">
        <Badge tone="neutral" icon="info">Not medical advice</Badge>
        <Link to="/scan" className="btn btn-primary">
          <Icon name="scan" size={18} /> Scan another product
        </Link>
      </div>
    </div>
  );
}
