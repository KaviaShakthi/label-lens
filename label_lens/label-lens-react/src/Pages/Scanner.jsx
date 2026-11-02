
import { useEffect, useState } from "react";
import "./Scanner.css";

function Scanner({
  setScreen,
  setImage,
  setResults,
  setScanId,
}) {
  const [selectedImage, setSelectedImage] = useState(null);
  const [selectedFile, setSelectedFile] = useState(null);

  const [audience, setAudience] = useState("");
  const [dietaryPreference, setDietaryPreference] = useState("none");
  const [allergies, setAllergies] = useState("");

  const [scanning, setScanning] = useState(false);
  const [scanStep, setScanStep] = useState("");

  // Load saved dietary preferences and allergies.
  useEffect(() => {
    try {
      const savedSettings = JSON.parse(
        localStorage.getItem("labelLensSettings") || "{}"
      );

      setDietaryPreference(
        savedSettings.dietaryPreference || "none"
      );

      setAllergies(savedSettings.allergies || "");
    } catch (error) {
      console.error("Could not load saved settings:", error);
    }
  }, []);

  // Select and preview a product image.
  function handleImageChange(event) {
    const file = event.target.files?.[0];

    // Allow the user to cancel the file picker.
    if (!file) return;

    if (!["image/jpeg", "image/png", "image/webp"].includes(file.type)) {
      alert("Please select a JPEG, PNG, or WEBP image.");
      event.target.value = "";
      return;
    }

    // Keep the upload within a reasonable size.
    if (file.size > 10 * 1024 * 1024) {
      alert("Image must be smaller than 10 MB.");
      event.target.value = "";
      return;
    }

    setSelectedFile(file);

    const reader = new FileReader();

    reader.onload = () => {
      if (typeof reader.result !== "string") {
        alert("Could not preview this image. Please try another one.");
        return;
      }

      setSelectedImage(reader.result);
      setImage(reader.result);
    };

    reader.onerror = () => {
      console.error("Image preview failed.");
      alert("Could not read this image. Please try again.");
    };

    reader.readAsDataURL(file);
  }

  // Safely extract an error message from different backend response formats.
  async function readResponse(response) {
    const responseText = await response.text();

    if (!responseText) {
      return {};
    }

    try {
      return JSON.parse(responseText);
    } catch {
      return { message: responseText };
    }
  }

  // Send the image and user preferences to Spring Boot.
  async function handleScan() {
    if (scanning) return;

    if (!selectedFile) {
      alert("Please select a product image.");
      return;
    }

    if (!audience) {
      alert("Please select who this product is for.");
      return;
    }

    try {
      setScanning(true);
      setScanStep("Preparing your product image...");

      const formData = new FormData();

      formData.append("image", selectedFile);
      formData.append("audience", audience);
      formData.append("dietaryPreference", dietaryPreference);
      formData.append("allergies", allergies);

      setScanStep("Sending image to Label Lens...");

      const response = await fetch(
        "http://localhost:8080/api/analyze",
        {
          method: "POST",
          body: formData,
        }
      );

      setScanStep("Analyzing ingredients and safety...");

      const data = await readResponse(response);

      if (!response.ok) {
        const errorMessage =
          data.message ||
          data.error ||
          `Analysis failed with HTTP ${response.status}.`;

        throw new Error(errorMessage);
      }

      console.log("Groq API response:", data);

      /*
       * The backend may return either:
       *
       * { scanId: 3, analysis: { ... } }
       *
       * or the analysis object directly:
       *
       * { productName: "...", safetyScore: 75, ... }
       *
       * Extract the actual analysis object for Results.jsx.
       */
      const analysis =
        data.analysis ??
        data.results ??
        data;

      if (
        !analysis ||
        typeof analysis !== "object" ||
        Array.isArray(analysis)
      ) {
        throw new Error(
          "The backend returned an invalid analysis response."
        );
      }

      console.log("Extracted product analysis:", analysis);

      /*
       * Basic validation to catch an incorrect response shape.
       * The full field mapping must match Results.jsx.
       */
      const hasRecognizableFields = [
        "productName",
        "safetyScore",
        "summary",
        "safetySummary",
        "ingredients",
      ].some((field) =>
        Object.prototype.hasOwnProperty.call(analysis, field)
      );

      if (!hasRecognizableFields) {
        console.error("Unexpected analysis structure:", data);

        throw new Error(
          "The response does not contain recognizable product analysis fields. Check the backend response."
        );
      }

      // Save the actual analysis, not the scan wrapper.
      setResults(analysis);

      // Preserve the selected image for the Results screen.
      setImage(selectedImage);

      // Preserve the database scan ID if the backend returned one.
      if (setScanId) {
        setScanId(data.scanId ?? analysis.scanId ?? null);
      }

      setScanStep("Analysis completed!");

      // Navigate only after valid data has been received.
      setScreen("results");
    } catch (error) {
      console.error("Product scan failed:", error);

      alert(
        error.message ||
          "Could not analyze the product. Check that the backend is running."
      );
    } finally {
      setScanning(false);
      setScanStep("");
    }
  }

  return (
    <main className="scanner-page">
      <div className="scanner-header">
        <span className="section-label">PRODUCT SCANNER</span>

        <h1>
          What's really
          <span> inside?</span>
        </h1>

        <p>
          Upload a clear photo of the product label and we'll analyze
          its ingredients, safety, and more.
        </p>
      </div>

      {!scanning ? (
        <div className="scanner-container">
          {/* Image upload */}
          <section className="upload-section">
            <h2>1. Add your product</h2>

            {!selectedImage ? (
              <label className="upload-box">
                <div className="upload-icon">📷</div>

                <h3>Upload product label</h3>

                <p>Click to choose an image from your device</p>

                <span className="upload-hint">
                  PNG, JPG, JPEG, or WEBP
                </span>

                <input
                  type="file"
                  accept="image/png,image/jpeg,image/webp"
                  onChange={handleImageChange}
                  hidden
                />
              </label>
            ) : (
              <div className="image-preview">
                <img
                  src={selectedImage}
                  alt="Selected product label"
                />

                <label className="change-image">
                  Change Image

                  <input
                    type="file"
                    accept="image/png,image/jpeg,image/webp"
                    onChange={handleImageChange}
                    hidden
                  />
                </label>
              </div>
            )}
          </section>

          {/* Audience selection */}
          <section className="audience-section">
            <h2>2. Who is this product for?</h2>

            <p className="audience-description">
              We'll tailor the analysis based on your selection.
            </p>

            <div className="audience-grid">
              <button
                type="button"
                className={`audience-card ${
                  audience === "adult" ? "selected" : ""
                }`}
                aria-pressed={audience === "adult"}
                onClick={() => setAudience("adult")}
              >
                <span className="audience-icon">🧑</span>
                <span className="audience-title">Adult</span>
                <span className="audience-text">
                  General health &amp; safety
                </span>
              </button>

              <button
                type="button"
                className={`audience-card ${
                  audience === "kids" ? "selected" : ""
                }`}
                aria-pressed={audience === "kids"}
                onClick={() => setAudience("kids")}
              >
                <span className="audience-icon">🧒</span>
                <span className="audience-title">Kids</span>
                <span className="audience-text">
                  Child-focused analysis
                </span>
              </button>

              <button
                type="button"
                className={`audience-card ${
                  audience === "elder" ? "selected" : ""
                }`}
                aria-pressed={audience === "elder"}
                onClick={() => setAudience("elder")}
              >
                <span className="audience-icon">👴</span>
                <span className="audience-title">Elder</span>
                <span className="audience-text">
                  Age-sensitive analysis
                </span>
              </button>
            </div>
          </section>

          {/* Saved preferences */}
          <section className="scanner-settings-info">
            <div>
              <strong>Personal preferences</strong>

              <p>
                {dietaryPreference === "none"
                  ? "No dietary preference"
                  : dietaryPreference}

                {allergies
                  ? ` • Allergies: ${allergies}`
                  : " • No allergies added"}
              </p>
            </div>

            <button
              type="button"
              onClick={() => setScreen("settings")}
            >
              Edit Settings
            </button>
          </section>

          {/* Start analysis */}
          <button
            type="button"
            className="start-scan-btn"
            onClick={handleScan}
            disabled={!selectedFile || !audience}
          >
            🔍 Analyze Product
          </button>
        </div>
      ) : (
        /* Processing screen */
        <div className="scanner-processing">
          <div className="processing-icon">🔍</div>

          <h2>Analyzing your product...</h2>

          <p>{scanStep}</p>

          <div className="processing-loader">
            <div className="loader-bar" />
          </div>

          <span className="processing-note">
            This may take a few seconds. Keep this page open.
          </span>
        </div>
      )}
    </main>
  );
}

export default Scanner;
