export default function Logo({ compact = false }) {
  return (
    <span className="logo">
      <svg className="logo-mark" viewBox="0 0 32 32" aria-hidden="true">
        <rect x="2" y="2" width="28" height="28" rx="9" fill="currentColor" />
        <path d="M10 11h12M10 16h8M10 21h5" stroke="#fff" strokeWidth="2.4" strokeLinecap="round" />
        <circle cx="21.5" cy="20.5" r="3.6" fill="none" stroke="#f2b84b" strokeWidth="2.2" />
        <path d="m24.2 23.2 2.3 2.3" stroke="#f2b84b" strokeWidth="2.2" strokeLinecap="round" />
      </svg>
      {!compact && <span className="logo-text">Label Lens</span>}
    </span>
  );
}
