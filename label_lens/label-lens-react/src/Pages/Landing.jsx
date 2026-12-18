import { Link } from "react-router-dom";
import Icon from "../Components/Icon";

const FEATURES = [
  {
    icon: "flask",
    title: "Ingredients, explained",
    text: "Plain-language explanations of what each ingredient does, with concerns separated by how strong the evidence is.",
  },
  {
    icon: "target",
    title: "Personal suitability",
    text: "Checks the label against your allergies, sensitivities, diet and preferences, and shows exactly why.",
  },
  {
    icon: "search",
    title: "Claim check",
    text: "Compares “natural”, “chemical-free” and “eco-friendly” claims with what the label actually shows.",
  },
  {
    icon: "shield-check",
    title: "Verified alternatives",
    text: "Suggests products from an open product database, never invented names, brands or ingredient lists.",
  },
  {
    icon: "recycle",
    title: "Disposal guide",
    text: "Identifies packaging materials only from real evidence and explains how to dispose of each part.",
  },
  {
    icon: "lock",
    title: "Private by design",
    text: "Only the profile details relevant to a product are shared with the AI. Your name and email never are.",
  },
];

const STEPS = [
  { icon: "camera", title: "Snap the label", text: "Upload a photo of the ingredient list. Add the front of pack for claims and recycling symbols." },
  { icon: "edit", title: "Check the text", text: "The text is read on your device. Fix any OCR mistakes, or type the ingredients yourself." },
  { icon: "sparkles", title: "Get your analysis", text: "AI analysis validated by Label Lens, personalised to your profile and saved to your history." },
];

export default function Landing() {
  return (
    <div className="landing">
      <section className="hero">
        <div className="hero-copy">
          <span className="eyebrow">
            <Icon name="sparkles" size={16} /> AI-powered label analysis
          </span>
          <h1>
            Know what's really <em>inside</em> the products you use.
          </h1>
          <p className="lead">
            Label Lens reads ingredient labels, explains them in plain language and checks them against your allergies
            and preferences, without guesswork or invented facts.
          </p>
          <div className="hero-actions">
            <Link to="/register" className="btn btn-primary btn-lg">
              Create free account <Icon name="arrow-right" size={18} />
            </Link>
            <Link to="/login" className="btn btn-secondary btn-lg">
              Sign in
            </Link>
          </div>
          <ul className="hero-points">
            <li>
              <Icon name="check" size={16} /> Works with food, skincare and household products
            </li>
            <li>
              <Icon name="check" size={16} /> You review every scan before it is analysed
            </li>
          </ul>
        </div>

        <div className="hero-visual" aria-hidden="true">
          <div className="label-mock">
            <div className="label-mock-top">
              <span className="dot" />
              <span className="dot" />
              <span className="dot" />
            </div>
            <div className="label-lines">
              <span className="w80" />
              <span className="w95" />
              <span className="w70 hl-bad" />
              <span className="w90" />
              <span className="w60 hl-good" />
              <span className="w85" />
              <span className="w50 hl-warn" />
            </div>
            <div className="scan-beam" />
          </div>
          <div className="float-chip chip-a">
            <Icon name="check-circle" size={16} /> Glycerin · humectant
          </div>
          <div className="float-chip chip-b">
            <Icon name="alert-triangle" size={16} /> Matches your avoid list
          </div>
          <div className="float-chip chip-c">
            <Icon name="recycle" size={16} /> Cap: PP 5
          </div>
        </div>
      </section>

      <section className="landing-section" aria-labelledby="how">
        <div className="section-intro">
          <span className="eyebrow">How it works</span>
          <h2 id="how">From label to clarity in three steps</h2>
        </div>
        <ol className="steps">
          {STEPS.map((step, index) => (
            <li key={step.title} className="step">
              <span className="step-index">{index + 1}</span>
              <span className="step-icon">
                <Icon name={step.icon} size={22} />
              </span>
              <h3>{step.title}</h3>
              <p>{step.text}</p>
            </li>
          ))}
        </ol>
      </section>

      <section className="landing-section" aria-labelledby="features">
        <div className="section-intro">
          <span className="eyebrow">What you get</span>
          <h2 id="features">More than an ingredient list</h2>
        </div>
        <div className="feature-grid">
          {FEATURES.map((feature) => (
            <article key={feature.title} className="feature">
              <span className="feature-icon">
                <Icon name={feature.icon} size={22} />
              </span>
              <h3>{feature.title}</h3>
              <p>{feature.text}</p>
            </article>
          ))}
        </div>
      </section>

      <section className="landing-section trust" aria-labelledby="trust">
        <div className="trust-card">
          <div>
            <span className="eyebrow">Accuracy first</span>
            <h2 id="trust">What Label Lens will never do</h2>
            <p className="muted">
              AI can be wrong, so Label Lens checks the AI's answer before showing it. Ingredients, claims and packaging
              details that can't be matched to your label are removed.
            </p>
          </div>
          <ul className="never-list">
            <li><Icon name="x" size={16} /> Diagnose conditions or recommend treatment</li>
            <li><Icon name="x" size={16} /> Invent products, brands, prices or certifications</li>
            <li><Icon name="x" size={16} /> Call an ingredient harmful because it “sounds chemical”</li>
            <li><Icon name="x" size={16} /> Claim packaging is recyclable without evidence</li>
          </ul>
        </div>
      </section>

      <section className="cta-band">
        <h2>Ready to read between the lines?</h2>
        <p>Set up your profile in two minutes and scan your first product.</p>
        <Link to="/register" className="btn btn-accent btn-lg">
          Get started free <Icon name="arrow-right" size={18} />
        </Link>
      </section>
    </div>
  );
}
