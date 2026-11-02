import "./Navbar.css";
function Navbar({ setScreen }) {
  return (
    <nav className="navbar">
      <div
        className="navbar-logo"
        onClick={() => setScreen("home")}
      >
        <div className="logo-icon">🏷️</div>

        <div className="logo-text">
          <span className="logo-name">Label Lens</span>
          <span className="logo-tagline">AI Product Scanner</span>
        </div>
      </div>

      <div className="nav-links">
        <button
          className="nav-link"
          onClick={() => setScreen("home")}
        >
          Home
        </button>

        <button
          className="nav-link"
          onClick={() => setScreen("scanner")}
        >
          Scan
        </button>

        <button
          className="nav-link"
          onClick={() => setScreen("results")}
        >
          Results
        </button>

        <button
          className="nav-link"
          onClick={() => setScreen("settings")}
        >
          Settings
        </button>
      </div>

      <button
        className="mobile-scan-btn"
        onClick={() => setScreen("scanner")}
      >
        Scan
      </button>
    </nav>
  );
}

export default Navbar;