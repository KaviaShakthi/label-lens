import "./Home.css";
function Home({ setScreen }) {
  return (
    <main className="home-page">

      {/* HERO */}
      <section className="hero-section">
        <div className="hero-content">

          <div className="hero-badge">
            ✨ AI-Powered Product Intelligence
          </div>

          <h1>
            Know what's really
            <span> inside your product.</span>
          </h1>

          <p className="hero-description">
            Scan a product label and turn complicated
            ingredient information into simple,
            meaningful insights.
          </p>

          <button
            className="primary-btn"
            onClick={() => setScreen("scanner")}
          >
            Scan a Product
            <span>→</span>
          </button>

        </div>

        <div className="hero-visual">
          <div className="scan-card">

            <div className="scan-card-header">
              <span>Product Analysis</span>
              <span className="status-dot">●</span>
            </div>

            <div className="score-circle">
              <strong>8.2</strong>
              <span>/10</span>
            </div>

            <p className="score-label">
              Safety Score
            </p>

            <div className="analysis-item">
              <span>🧪</span>
              <div>
                <strong>Ingredients</strong>
                <small>Analyzed</small>
              </div>
            </div>

            <div className="analysis-item">
              <span>⚠️</span>
              <div>
                <strong>Warnings</strong>
                <small>2 found</small>
              </div>
            </div>

            <div className="analysis-item">
              <span>🌱</span>
              <div>
                <strong>Environment</strong>
                <small>Low impact</small>
              </div>
            </div>

          </div>
        </div>
      </section>


      {/* WHAT IS LABEL LENS */}
      <section className="info-section">

        <div className="section-label">
          ABOUT LABEL LENS
        </div>

        <h2>
          Understand the label.
          <br />
          Make better decisions.
        </h2>

        <p className="section-description">
          Product labels can be difficult to understand.
          Label Lens uses OCR and AI to read the label,
          analyze its contents, and explain what actually
          matters in a simple way.
        </p>

      </section>


      {/* HOW IT WORKS */}
      <section className="how-section">

        <div className="section-heading">
          <div className="section-label">
            HOW IT WORKS
          </div>

          <h2>
            From label to insight
            <br />
            in three steps.
          </h2>
        </div>

        <div className="steps-grid">

          <div className="step-card">
            <div className="step-number">
              01
            </div>

            <div className="step-icon">
              📸
            </div>

            <h3>
              Scan
            </h3>

            <p>
              Upload a product label or capture
              one using your camera.
            </p>
          </div>


          <div className="step-card">
            <div className="step-number">
              02
            </div>

            <div className="step-icon">
              🔎
            </div>

            <h3>
              Read
            </h3>

            <p>
              Tesseract extracts the text and
              ingredients from the product label.
            </p>
          </div>


          <div className="step-card">
            <div className="step-number">
              03
            </div>

            <div className="step-icon">
              🤖
            </div>

            <h3>
              Analyze
            </h3>

            <p>
              Gemini analyzes the information and
              produces an easy-to-understand result.
            </p>
          </div>

        </div>

      </section>


      {/* WHAT YOU GET */}
      <section className="features-section">

        <div className="section-label">
          WHAT YOU'LL DISCOVER
        </div>

        <h2>
          More than just ingredients.
        </h2>

        <div className="features-grid">

          <div className="feature-card">
            <span>🛡️</span>
            <h3>Safety Score</h3>
            <p>
              Get a simple score that summarizes
              the product analysis.
            </p>
          </div>

          <div className="feature-card">
            <span>🧪</span>
            <h3>Ingredients</h3>
            <p>
              Understand complicated ingredients
              and what they mean.
            </p>
          </div>

          <div className="feature-card">
            <span>⚠️</span>
            <h3>Warnings</h3>
            <p>
              Highlight ingredients or nutritional
              concerns that deserve attention.
            </p>
          </div>

          <div className="feature-card">
            <span>❤️</span>
            <h3>Health Insights</h3>
            <p>
              Receive an easy-to-understand health
              interpretation of the product.
            </p>
          </div>

          <div className="feature-card">
            <span>🌱</span>
            <h3>Environmental Impact</h3>
            <p>
              Learn about the environmental aspects
              of the product.
            </p>
          </div>

          <div className="feature-card">
            <span>🟢</span>
            <h3>Greenwashing</h3>
            <p>
              Identify potentially misleading
              environmental claims.
            </p>
          </div>

        </div>

      </section>


      {/* CTA */}
      <section className="cta-section">

        <div className="cta-content">

          <div className="cta-icon">
            🏷️
          </div>

          <h2>
            Ready to see what's
            really inside?
          </h2>

          <p>
            Scan your first product and let
            Label Lens do the reading.
          </p>

          <button
            className="primary-btn"
            onClick={() => setScreen("scanner")}
          >
            Start Scanning
            <span>→</span>
          </button>

        </div>

      </section>


      {/* FOOTER */}
      <footer className="home-footer">

        <div className="footer-logo">
          🏷️ Label Lens
        </div>

        <p>
          AI-powered product label analysis.
        </p>

        <span>
          © 2026 Label Lens
        </span>

      </footer>

    </main>
  );
}

export default Home;