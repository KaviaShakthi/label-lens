import { useEffect, useRef, useState } from "react";
import { Link, NavLink, Outlet, useLocation, useNavigate } from "react-router-dom";
import { useAuth } from "../context/AuthContext";
import Icon from "./Icon";
import Logo from "./Logo";

const NAV = [
  { to: "/dashboard", label: "Home", icon: "home" },
  { to: "/history", label: "History", icon: "history" },
  { to: "/scan", label: "Scan", icon: "scan", primary: true },
  { to: "/profile", label: "Profile", icon: "user" },
  { to: "/account", label: "Account", icon: "settings" },
];

function useScrollTop() {
  const { pathname } = useLocation();
  useEffect(() => {
    window.scrollTo({ top: 0 });
  }, [pathname]);
}

/** Shell for signed-in pages: top bar on desktop, bottom tab bar on mobile. */
export function AppLayout() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const [menuOpen, setMenuOpen] = useState(false);
  const menuRef = useRef(null);
  useScrollTop();

  useEffect(() => {
    const close = (event) => {
      if (menuRef.current && !menuRef.current.contains(event.target)) setMenuOpen(false);
    };
    const onKey = (event) => event.key === "Escape" && setMenuOpen(false);
    document.addEventListener("mousedown", close);
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("mousedown", close);
      document.removeEventListener("keydown", onKey);
    };
  }, []);

  const initial = (user?.displayName || user?.email || "?").trim().charAt(0).toUpperCase();

  return (
    <div className="app-shell">
      <a className="skip-link" href="#main">
        Skip to content
      </a>
      <header className="topbar">
        <div className="topbar-inner">
          <Link to="/dashboard" className="topbar-brand" aria-label="Label Lens home">
            <Logo />
          </Link>
          <nav className="topnav" aria-label="Main">
            {NAV.filter((item) => !item.primary && item.to !== "/account").map((item) => (
              <NavLink key={item.to} to={item.to} className="topnav-link">
                {item.label}
              </NavLink>
            ))}
          </nav>
          <div className="topbar-actions">
            <Link to="/scan" className="btn btn-primary btn-sm topbar-scan">
              <Icon name="scan" size={18} />
              <span>Scan product</span>
            </Link>
            <div className="account-menu" ref={menuRef}>
              <button
                className="avatar-btn"
                aria-haspopup="menu"
                aria-expanded={menuOpen}
                onClick={() => setMenuOpen((open) => !open)}
                aria-label="Account menu"
              >
                {initial}
              </button>
              {menuOpen && (
                <div className="menu" role="menu">
                  <div className="menu-header">
                    <strong>{user?.displayName || "Your account"}</strong>
                    <span>{user?.email}</span>
                  </div>
                  <button role="menuitem" onClick={() => { setMenuOpen(false); navigate("/profile"); }}>
                    <Icon name="user" size={18} /> Profile & preferences
                  </button>
                  <button role="menuitem" onClick={() => { setMenuOpen(false); navigate("/account"); }}>
                    <Icon name="settings" size={18} /> Account settings
                  </button>
                  <button
                    role="menuitem"
                    className="menu-danger"
                    onClick={async () => {
                      setMenuOpen(false);
                      await logout();
                      navigate("/");
                    }}
                  >
                    <Icon name="logout" size={18} /> Sign out
                  </button>
                </div>
              )}
            </div>
          </div>
        </div>
      </header>

      <main id="main" className="app-main">
        <Outlet />
      </main>

      <nav className="tabbar" aria-label="Main">
        {NAV.map((item) => (
          <NavLink key={item.to} to={item.to} className={`tab ${item.primary ? "tab-primary" : ""}`}>
            <span className="tab-icon">
              <Icon name={item.icon} size={item.primary ? 24 : 22} />
            </span>
            <span className="tab-label">{item.label}</span>
          </NavLink>
        ))}
      </nav>
    </div>
  );
}

/** Shell for public pages (landing, sign in, register). */
export function PublicLayout() {
  const { status } = useAuth();
  useScrollTop();
  const signedIn = status === "authenticated";
  return (
    <div className="public-shell">
      <a className="skip-link" href="#main">
        Skip to content
      </a>
      <header className="public-header">
        <Link to="/" aria-label="Label Lens home">
          <Logo />
        </Link>
        <nav className="public-actions" aria-label="Account">
          {signedIn ? (
            <Link to="/dashboard" className="btn btn-primary btn-sm">
              Open app
            </Link>
          ) : (
            <>
              <Link to="/login" className="btn btn-ghost btn-sm">
                Sign in
              </Link>
              <Link to="/register" className="btn btn-primary btn-sm">
                Get started
              </Link>
            </>
          )}
        </nav>
      </header>
      <main id="main">
        <Outlet />
      </main>
      <footer className="site-footer">
        <div className="footer-inner">
          <Logo />
          <p>
            Label Lens explains product labels using the information you provide. It is not medical advice and does
            not replace professional guidance.
          </p>
          <span>© {new Date().getFullYear()} Label Lens</span>
        </div>
      </footer>
    </div>
  );
}
