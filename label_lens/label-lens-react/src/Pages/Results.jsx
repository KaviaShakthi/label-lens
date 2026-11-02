import { useEffect, useState } from "react";
import "./Results.css";

/*
 * Safely parse JSON strings when the backend returns
 * serialized analysis instead of a regular object.
 */
function parseData(data) {
  if (typeof data !== "string") {
    return data;
  }

  try {
    return JSON.parse(data);
  } catch {
    return data;
  }
}

/*
 * Handle response structures such as:
 *
 * { productName: "...", safetyScore: 80, ... }
 *
 * or:
 *
 * { scanId: 3, analysis: { productName: "...", ... } }
 */
function normalizeAnalysis(data) {
  let current = parseData(data);

  if (!current || typeof current !== "object") {
    return {};
  }

  for (let i = 0; i < 3; i++) {
    const nested = parseData(current.analysis);

    if (
      nested &&
      typeof nested === "object" &&
      !Array.isArray(nested)
    ) {
      const hasAnalysisFields = [
        "productName",
        "safetyScore",
        "summary",
        "safetySummary",
        "ingredients",
        "warnings",
        "dietaryMatch",
        "audienceAnalysis",
      ].some((key) => nested[key] !== undefined);

      if (hasAnalysisFields) {
        current = nested;
        continue;
      }
    }

    break;
  }

  return current;
}

/*
 * Convert ingredients into the structure used by the UI.
 */
function normalizeIngredients(ingredients) {
  if (!Array.isArray(ingredients)) {
    return [];
  }

  return ingredients.map((ingredient) => {
    if (typeof ingredient === "string") {
      return {
        name: ingredient,
        whatItIs: "Not specified in the analysis.",
        purpose: "Not specified in the analysis.",
        whyItMatters: "No additional information provided.",
      };
    }

    return {
      ...ingredient,
      name: ingredient.name || "Unknown ingredient",
      whatItIs:
        ingredient.whatItIs ||
        ingredient.description ||
        "Not specified in the analysis.",
      purpose:
        ingredient.purpose ||
        "Not specified in the analysis.",
      whyItMatters:
        ingredient.whyItMatters ||
        ingredient.concern ||
        "No additional information provided.",
    };
  });
}

/*
 * Warnings can be strings or objects.
 */
function normalizeWarnings(warnings) {
  if (!Array.isArray(warnings)) {
    return [];
  }

  return warnings.map((warning) => {
    if (typeof warning === "string") {
      return {
        title: "Product warning",
        description: warning,
        severity: "medium",
        type: "",
      };
    }

    return {
      title: warning.title || warning.name || "Product warning",
      description:
        warning.description ||
        warning.reason ||
        warning.message ||
        "No description provided.",
      severity: warning.severity || "medium",
      type: warning.type || "",
    };
  });
}

function normalizeStringList(items) {
  if (!Array.isArray(items)) {
    return [];
  }

  return items.map((item) => {
    if (typeof item === "string") {
      return item;
    }

    return item?.name || item?.description || String(item);
  });
}

function Results({ results, image, setScreen }) {
  const [history, setHistory] = useState([]);
  const [selectedScan, setSelectedScan] = useState(null);
  const [activeAudience, setActiveAudience] = useState("adult");

  /*
   * Load existing scan history.
   */
  useEffect(() => {
    try {
      const savedHistory = JSON.parse(
        localStorage.getItem("labelLensHistory") || "[]"
      );

      setHistory(
        Array.isArray(savedHistory) ? savedHistory : []
      );
    } catch (error) {
      console.error("Could not load scan history:", error);
      setHistory([]);
    }
  }, []);

  /*
   * Normalize the latest API result, open it automatically,
   * and save it to browser history.
   */
  useEffect(() => {
    if (!results) {
      return;
    }

    const analysis = normalizeAnalysis(results);

    if (Object.keys(analysis).length === 0) {
      console.error("The analysis response is empty:", results);
      return;
    }

    const scanId =
      results.scanId ??
      results.id ??
      Date.now();

    const scan = {
      id: scanId,
      productName:
        analysis.productName || "Unknown Product",
      safetyScore: analysis.safetyScore ?? null,
      image: image || null,
      audience: activeAudience,
      date: new Date().toLocaleString(),
      results: analysis,
    };

    // Show the new analysis immediately.
    setSelectedScan(scan);

    try {
      const existingHistory = JSON.parse(
        localStorage.getItem("labelLensHistory") || "[]"
      );

      const safeHistory = Array.isArray(existingHistory)
        ? existingHistory
        : [];

      const alreadySaved = safeHistory.some(
        (item) => String(item.id) === String(scan.id)
      );

      if (!alreadySaved) {
        const updatedHistory = [scan, ...safeHistory];

        localStorage.setItem(
          "labelLensHistory",
          JSON.stringify(updatedHistory)
        );

        setHistory(updatedHistory);
      } else {
        setHistory(safeHistory);
      }
    } catch (error) {
      console.error("Could not save scan history:", error);
    }
  }, [results, image]);

  /*
   * Open a previously saved scan.
   */
  function openScan(scan) {
    setSelectedScan(scan);
    setActiveAudience(scan.audience || "adult");
  }

  /*
   * Delete a saved scan.
   */
  function deleteScan(event, id) {
    event.stopPropagation();

    if (!window.confirm("Delete this scan?")) {
      return;
    }

    const updatedHistory = history.filter(
      (scan) => String(scan.id) !== String(id)
    );

    localStorage.setItem(
      "labelLensHistory",
      JSON.stringify(updatedHistory)
    );

    setHistory(updatedHistory);

    if (
      selectedScan &&
      String(selectedScan.id) === String(id)
    ) {
      setSelectedScan(null);
    }
  }

  /*
   * HISTORY SCREEN
   */
  if (!selectedScan) {
    return (
      <main className="results-page">
        <div className="results-header">
          <span className="section-label">
            SCAN HISTORY
          </span>

          <h1>
            Your <span>scans</span>
          </h1>

          <p>
            Products you've analyzed with Label Lens.
          </p>
        </div>

        {history.length === 0 ? (
          <div className="empty-history">
            <div className="empty-history-icon">
              🔍
            </div>

            <h2>No scans yet</h2>

            <p>
              Scan a product label and your analysis
              will appear here.
            </p>

            <button
              className="start-new-scan-btn"
              onClick={() => setScreen("scanner")}
            >
              Scan a Product
            </button>
          </div>
        ) : (
          <div className="history-container">
            {history.map((scan) => (
              <article
                key={scan.id}
                className="history-card"
                onClick={() => openScan(scan)}
              >
                <div className="history-image">
                  {scan.image ? (
                    <img
                      src={scan.image}
                      alt={scan.productName}
                    />
                  ) : (
                    <span>📦</span>
                  )}
                </div>

                <div className="history-info">
                  <h2>{scan.productName}</h2>

                  <p>{scan.date}</p>

                  <span className="history-audience">
                    {scan.audience || "adult"}
                  </span>
                </div>

                <div className="history-score">
                  <span>Safety</span>

                  <strong>
                    {scan.safetyScore ?? "N/A"}
                  </strong>

                  <small>
                    {scan.safetyScore != null ? "/ 100" : ""}
                  </small>
                </div>

                <button
                  className="delete-scan-btn"
                  onClick={(event) =>
                    deleteScan(event, scan.id)
                  }
                  aria-label="Delete scan"
                >
                  🗑️
                </button>
              </article>
            ))}
          </div>
        )}

        <button
          className="results-back-btn"
          onClick={() => setScreen("home")}
        >
          ← Back to Home
        </button>
      </main>
    );
  }

  /*
   * CURRENTLY SELECTED ANALYSIS
   */
  const analysis = normalizeAnalysis(selectedScan.results);

  const ingredients = normalizeIngredients(
    analysis.ingredients
  );

  const warnings = normalizeWarnings(
    analysis.warnings
  );

  const allergens = normalizeStringList(
    analysis.allergens
  );

  const positivePoints = normalizeStringList(
    analysis.positivePoints
  );

  const healthInsights = analysis.healthInsights || {};
  const personalRisk = analysis.personalRisk || {};
  const environmentalImpact =
    analysis.environmentalImpact || {};
  const greenwashing = analysis.greenwashing || {};

  /*
   * Support the fields used in the current Groq prompt.
   */
  const dietaryMatch = analysis.dietaryMatch || {};

  const audienceAnalysis =
    analysis.audienceAnalysis || {};

  const riskLevel =
    personalRisk.level ??
    (
      typeof dietaryMatch.matches === "boolean"
        ? dietaryMatch.matches
          ? "Match"
          : "Review"
        : "Unknown"
    );

  const riskReason =
    personalRisk.reason ||
    dietaryMatch.reason ||
    "No personal risk information was provided.";

  const audienceInsight =
    typeof healthInsights[activeAudience] === "string"
      ? healthInsights[activeAudience]
      : (
          audienceAnalysis.reason ||
          "Audience-specific insights were not provided."
        );

  const safetySummary =
    analysis.safetySummary ||
    analysis.summary ||
    "No safety summary was provided.";

  const safetyScore = analysis.safetyScore;

  return (
    <main className="results-page">
      {/* DETAIL HEADER */}
      <div className="detail-header">
        <button
          className="back-history-btn"
          onClick={() => setSelectedScan(null)}
        >
          ← Scan History
        </button>

        <span className="section-label">
          PRODUCT ANALYSIS
        </span>

        <h1>
          {analysis.productName || "Unknown Product"}
        </h1>

        <p>
          Analyzed on {selectedScan.date}
        </p>
      </div>

      {/* PRODUCT OVERVIEW */}
      <section className="product-overview">
        <div className="product-image-large">
          {selectedScan.image ? (
            <img
              src={selectedScan.image}
              alt={analysis.productName || "Scanned product"}
            />
          ) : (
            <span>📦</span>
          )}
        </div>

        <div className="score-card">
          <span className="score-label">
            SAFETY SCORE
          </span>

          <div className="score-value">
            {safetyScore ?? "N/A"}

            <small>
              {safetyScore != null ? "/100" : ""}
            </small>
          </div>

          <p>{safetySummary}</p>
        </div>
      </section>

      {/* PERSONAL RISK */}
      <section className="result-section">
        <div className="result-section-header">
          <span className="result-icon">⚠️</span>

          <div>
            <h2>Personal Risk</h2>

            <p>
              Based on the dietary preferences and
              allergies supplied for this scan.
            </p>
          </div>
        </div>

        <div className="personal-risk-card">
          <span
            className={`risk-level ${
              String(riskLevel).toLowerCase()
            }`}
          >
            {riskLevel}
          </span>

          <p>{riskReason}</p>

          {allergens.length > 0 && (
            <div className="allergen-list">
              <strong>Allergens identified:</strong>

              <ul>
                {allergens.map((allergen, index) => (
                  <li key={index}>{allergen}</li>
                ))}
              </ul>
            </div>
          )}
        </div>
      </section>

      {/* WARNINGS */}
      <section className="result-section">
        <div className="result-section-header">
          <span className="result-icon">🚨</span>

          <div>
            <h2>Warnings</h2>

            <p>
              Potential concerns identified from
              the product label.
            </p>
          </div>
        </div>

        {warnings.length > 0 ? (
          <div className="warnings-list">
            {warnings.map((warning, index) => (
              <div
                className="warning-card"
                key={index}
              >
                <div className="warning-top">
                  <h3>{warning.title}</h3>

                  <span
                    className={`severity ${
                      String(warning.severity).toLowerCase()
                    }`}
                  >
                    {warning.severity}
                  </span>
                </div>

                <p>{warning.description}</p>

                {warning.type && (
                  <small>{warning.type}</small>
                )}
              </div>
            ))}
          </div>
        ) : (
          <div className="no-data-card">
            No specific warnings were provided by the analysis.
          </div>
        )}
      </section>

      {/* INGREDIENTS */}
      <section className="result-section">
        <div className="result-section-header">
          <span className="result-icon">🧪</span>

          <div>
            <h2>Ingredients</h2>

            <p>
              Ingredients identified from the product label.
            </p>
          </div>
        </div>

        {ingredients.length > 0 ? (
          <div className="ingredients-list">
            {ingredients.map((ingredient, index) => (
              <article
                className="ingredient-card"
                key={index}
              >
                <h3>{ingredient.name}</h3>

                {ingredient.percentage != null && (
                  <p>
                    <strong>Percentage:</strong>{" "}
                    {ingredient.percentage}
                  </p>
                )}

                <div className="ingredient-detail">
                  <strong>What it is</strong>
                  <p>{ingredient.whatItIs}</p>
                </div>

                <div className="ingredient-detail">
                  <strong>Purpose</strong>
                  <p>{ingredient.purpose}</p>
                </div>

                <div className="ingredient-detail">
                  <strong>Why it matters</strong>
                  <p>{ingredient.whyItMatters}</p>
                </div>
              </article>
            ))}
          </div>
        ) : (
          <div className="no-data-card">
            No ingredient information was provided.
            Check whether the label was readable and
            whether the AI returned an ingredients array.
          </div>
        )}
      </section>

      {/* POSITIVE POINTS */}
      <section className="result-section">
        <div className="result-section-header">
          <span className="result-icon">✅</span>

          <div>
            <h2>Positive Points</h2>

            <p>
              Potential benefits identified in the analysis.
            </p>
          </div>
        </div>

        {positivePoints.length > 0 ? (
          <ul className="positive-points-list">
            {positivePoints.map((point, index) => (
              <li key={index}>{point}</li>
            ))}
          </ul>
        ) : (
          <div className="no-data-card">
            No positive points were provided.
          </div>
        )}
      </section>

      {/* HEALTH INSIGHTS */}
      <section className="result-section">
        <div className="result-section-header">
          <span className="result-icon">👥</span>

          <div>
            <h2>Health Insights</h2>

            <p>
              Product information for different audiences.
            </p>
          </div>
        </div>

        <div className="audience-tabs">
          <button
            className={
              activeAudience === "adult" ? "active" : ""
            }
            onClick={() => setActiveAudience("adult")}
          >
            🧑 Adult
          </button>

          <button
            className={
              activeAudience === "kids" ? "active" : ""
            }
            onClick={() => setActiveAudience("kids")}
          >
            🧒 Kids
          </button>

          <button
            className={
              activeAudience === "elder" ? "active" : ""
            }
            onClick={() => setActiveAudience("elder")}
          >
            👴 Elder
          </button>
        </div>

        <div className="health-insight-card">
          <p>{audienceInsight}</p>

          {typeof audienceAnalysis.suitable === "boolean" && (
            <p>
              <strong>Suitability:</strong>{" "}
              {audienceAnalysis.suitable
                ? "Suitable according to the analysis"
                : "Not considered suitable according to the analysis"}
            </p>
          )}
        </div>

        {!healthInsights[activeAudience] &&
          Object.keys(healthInsights).length === 0 && (
            <p className="analysis-note">
              The current analysis may contain insights for
              only one selected audience. Switching tabs
              does not generate new AI analysis.
            </p>
          )}
      </section>

      {/* ENVIRONMENTAL IMPACT */}
      <section className="result-section">
        <div className="result-section-header">
          <span className="result-icon">🌱</span>

          <div>
            <h2>Environmental Impact</h2>

            <p>
              What the visible packaging tells us.
            </p>
          </div>
        </div>

        <div className="environment-grid">
          <div className="environment-card">
            <h3>Summary</h3>

            <p>
              {environmentalImpact.summary ||
                "Environmental impact was not included in this analysis."}
            </p>
          </div>

          <div className="environment-card">
            <h3>Packaging</h3>

            <p>
              {environmentalImpact.packaging ||
                "Packaging material information was not provided."}
            </p>
          </div>

          <div className="environment-card">
            <h3>Recyclability</h3>

            <p>
              {environmentalImpact.recyclability ||
                "Recyclability was not assessed."}
            </p>
          </div>

          <div className="environment-card">
            <h3>Evidence</h3>

            <p>
              {environmentalImpact.evidence ||
                "No supporting environmental evidence was provided."}
            </p>
          </div>
        </div>
      </section>

      {/* GREENWASHING CHECK */}
      <section className="result-section">
        <div className="result-section-header">
          <span className="result-icon">🔎</span>

          <div>
            <h2>Greenwashing Check</h2>

            <p>
              Environmental claims found on the packaging.
            </p>
          </div>
        </div>

        <div className="greenwashing-card">
          <h3>Claims Found</h3>

          {Array.isArray(greenwashing.claimsFound) &&
          greenwashing.claimsFound.length > 0 ? (
            <ul>
              {greenwashing.claimsFound.map(
                (claim, index) => (
                  <li key={index}>{claim}</li>
                )
              )}
            </ul>
          ) : (
            <p>
              Environmental claims were not included in
              the current analysis. This does not prove
              that the packaging has no such claims.
            </p>
          )}

          <h3>Assessment</h3>

          <p>
            {greenwashing.assessment ||
              "A greenwashing assessment was not provided."}
          </p>

          <h3>Things to Check</h3>

          {Array.isArray(greenwashing.thingsToCheck) &&
          greenwashing.thingsToCheck.length > 0 ? (
            <ul>
              {greenwashing.thingsToCheck.map(
                (item, index) => (
                  <li key={index}>{item}</li>
                )
              )}
            </ul>
          ) : (
            <p>
              No additional checks were provided.
            </p>
          )}
        </div>
      </section>

      {/* ACTIONS */}
      <div className="results-actions">
        <button
          className="new-scan-btn"
          onClick={() => setScreen("scanner")}
        >
          🔍 Scan Another Product
        </button>

        <button
          className="history-action-btn"
          onClick={() => setSelectedScan(null)}
        >
          View Scan History
        </button>
      </div>
    </main>
  );
}

export default Results;
