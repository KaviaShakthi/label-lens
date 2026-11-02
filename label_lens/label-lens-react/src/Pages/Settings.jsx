import { useEffect, useState } from "react";
import "./Settings.css";

function Settings({ setScreen }) {
  const [dietaryPreference, setDietaryPreference] = useState("none");
  const [allergies, setAllergies] = useState("");
  const [saved, setSaved] = useState(false);

  useEffect(() => {
    const savedSettings =
      JSON.parse(localStorage.getItem("labelLensSettings")) || {};

    if (savedSettings.dietaryPreference) {
      setDietaryPreference(savedSettings.dietaryPreference);
    }

    if (savedSettings.allergies) {
      setAllergies(savedSettings.allergies);
    }
  }, []);

  function saveSettings() {
    const settings = {
      dietaryPreference,
      allergies,
    };

    localStorage.setItem(
      "labelLensSettings",
      JSON.stringify(settings)
    );

    setSaved(true);

    setTimeout(() => {
      setSaved(false);
    }, 2000);
  }

  function clearHistory() {
    const confirmed = window.confirm(
      "Are you sure you want to clear all scan history?"
    );

    if (!confirmed) return;

    localStorage.removeItem("labelLensHistory");

    alert("Scan history cleared.");
  }

  return (
    <main className="settings-page">

      {/* HEADER */}

      <div className="settings-header">
        <span className="section-label">
          PREFERENCES
        </span>

        <h1>
          Your
          <span> Settings</span>
        </h1>

        <p>
          Customize how Label Lens analyzes products for you.
        </p>
      </div>


      {/* DIETARY PREFERENCE */}

      <section className="settings-card">

        <div className="settings-card-header">

          <div className="settings-icon">
            🥗
          </div>

          <div>
            <h2>Dietary Preference</h2>
            <p>
              Used to personalize product analysis.
            </p>
          </div>

        </div>

        <select
          value={dietaryPreference}
          onChange={(event) =>
            setDietaryPreference(event.target.value)
          }
          className="settings-select"
        >
          <option value="none">
            No specific preference
          </option>

          <option value="vegetarian">
            Vegetarian
          </option>

          <option value="vegan">
            Vegan
          </option>

          <option value="halal">
            Halal
          </option>

          <option value="gluten-free">
            Gluten-free
          </option>
        </select>

      </section>


      {/* ALLERGIES */}

      <section className="settings-card">

        <div className="settings-card-header">

          <div className="settings-icon">
            ⚠️
          </div>

          <div>
            <h2>Allergies</h2>

            <p>
              Add allergies that Label Lens should consider
              during analysis.
            </p>
          </div>

        </div>

        <textarea
          className="allergy-input"
          value={allergies}
          onChange={(event) =>
            setAllergies(event.target.value)
          }
          placeholder="Example: peanuts, milk, shellfish"
          rows="4"
        />

        <span className="settings-hint">
          Separate multiple allergies with commas.
        </span>

      </section>


      {/* AI */}

      <section className="settings-card">

        <div className="settings-card-header">

          <div className="settings-icon">
            🤖
          </div>

          <div>
            <h2>AI Analysis</h2>

            <p>
              Label Lens uses Gemini through the secure
              backend server.
            </p>
          </div>

        </div>

        <div className="backend-status">

          <span className="status-dot"></span>

          <div>
            <strong>
              AI connection
            </strong>

            <p>
              Managed securely by the server
            </p>
          </div>

        </div>

      </section>


      {/* SAVE */}

      <div className="settings-save-area">

        <button
          className="save-settings-btn"
          onClick={saveSettings}
        >
          {saved ? "✓ Settings Saved" : "Save Settings"}
        </button>

      </div>


      {/* DATA */}

      <section className="settings-card danger-card">

        <div className="settings-card-header">

          <div className="settings-icon">
            🗑️
          </div>

          <div>
            <h2>Data</h2>

            <p>
              Remove your locally stored scan history.
            </p>
          </div>

        </div>

        <button
          className="clear-history-btn"
          onClick={clearHistory}
        >
          Clear Scan History
        </button>

      </section>


      {/* BACK */}

      <button
        className="settings-back-btn"
        onClick={() => setScreen("home")}
      >
        ← Back to Home
      </button>

    </main>
  );
}

export default Settings;