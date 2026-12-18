import { useEffect, useId, useState } from "react";
import Icon from "./Icon";

export function Spinner({ size = 18, label = "Loading" }) {
  return <span className="spinner" style={{ width: size, height: size }} role="status" aria-label={label} />;
}

export function Button({ variant = "primary", size = "md", loading = false, icon, iconRight, children, className = "", ...props }) {
  return (
    <button
      className={`btn btn-${variant} btn-${size} ${className}`}
      disabled={loading || props.disabled}
      aria-busy={loading || undefined}
      {...props}
    >
      {loading ? <Spinner size={16} /> : icon ? <Icon name={icon} size={18} /> : null}
      {children && <span>{children}</span>}
      {iconRight && !loading && <Icon name={iconRight} size={18} />}
    </button>
  );
}

export function Badge({ tone = "neutral", icon, children, className = "" }) {
  return (
    <span className={`badge badge-${tone} ${className}`}>
      {icon && <Icon name={icon} size={14} strokeWidth={2.2} />}
      {children}
    </span>
  );
}

export function Alert({ tone = "info", title, children, action, onDismiss }) {
  const icon = { info: "info", warn: "alert-triangle", bad: "x-circle", good: "check-circle" }[tone] ?? "info";
  return (
    <div className={`alert alert-${tone}`} role={tone === "bad" ? "alert" : "status"}>
      <Icon name={icon} size={20} className="alert-icon" />
      <div className="alert-body">
        {title && <strong className="alert-title">{title}</strong>}
        {children && <div className="alert-text">{children}</div>}
        {action && <div className="alert-action">{action}</div>}
      </div>
      {onDismiss && (
        <button className="icon-btn" onClick={onDismiss} aria-label="Dismiss">
          <Icon name="x" size={16} />
        </button>
      )}
    </div>
  );
}

export function Skeleton({ height = 16, width = "100%", radius = 8, className = "" }) {
  return <span className={`skeleton ${className}`} style={{ height, width, borderRadius: radius }} aria-hidden="true" />;
}

export function SkeletonCard({ lines = 3 }) {
  return (
    <div className="card skeleton-card" aria-hidden="true">
      <Skeleton height={20} width="40%" />
      {Array.from({ length: lines }).map((_, index) => (
        <Skeleton key={index} height={12} width={`${90 - index * 12}%`} />
      ))}
    </div>
  );
}

export function EmptyState({ icon = "search", title, children, action }) {
  return (
    <div className="empty-state">
      <div className="empty-icon">
        <Icon name={icon} size={28} />
      </div>
      <h3>{title}</h3>
      {children && <p>{children}</p>}
      {action}
    </div>
  );
}

export function ErrorState({ error, onRetry, title = "Something went wrong" }) {
  const [trackedError, setTrackedError] = useState(error);
  const [seconds, setSeconds] = useState(error?.retryAfter ?? 0);
  if (trackedError !== error) {
    // Reset the countdown when a new error arrives (adjusting state during render).
    setTrackedError(error);
    setSeconds(error?.retryAfter ?? 0);
  }
  useEffect(() => {
    if (seconds <= 0) return undefined;
    const timer = setTimeout(() => setSeconds((value) => value - 1), 1000);
    return () => clearTimeout(timer);
  }, [seconds]);
  return (
    <div className="error-state" role="alert">
      <div className="empty-icon tone-bad">
        <Icon name={error?.code === "NETWORK_ERROR" ? "globe" : "alert-triangle"} size={26} />
      </div>
      <h3>{title}</h3>
      <p>{error?.message ?? "Please try again."}</p>
      {onRetry && (
        <Button variant="secondary" icon="refresh" onClick={onRetry} disabled={seconds > 0}>
          {seconds > 0 ? `Try again in ${seconds}s` : "Try again"}
        </Button>
      )}
    </div>
  );
}

export function Disclosure({ summary, children, defaultOpen = false, className = "" }) {
  const [open, setOpen] = useState(defaultOpen);
  const id = useId();
  return (
    <div className={`disclosure ${open ? "is-open" : ""} ${className}`}>
      <button
        type="button"
        className="disclosure-trigger"
        aria-expanded={open}
        aria-controls={id}
        onClick={() => setOpen((value) => !value)}
      >
        <span className="disclosure-summary">{summary}</span>
        <Icon name="chevron-down" size={18} className="disclosure-chevron" />
      </button>
      <div id={id} className="disclosure-panel" hidden={!open}>
        {children}
      </div>
    </div>
  );
}

export function Field({ label, hint, error, children, htmlFor, optional }) {
  return (
    <div className={`field ${error ? "has-error" : ""}`}>
      {label && (
        <label className="field-label" htmlFor={htmlFor}>
          {label}
          {optional && <span className="optional">Optional</span>}
        </label>
      )}
      {children}
      {error ? (
        <span className="field-error" role="alert">
          {error}
        </span>
      ) : (
        hint && <span className="field-hint">{hint}</span>
      )}
    </div>
  );
}

export function Toggle({ checked, onChange, label, description, id }) {
  const autoId = useId();
  const inputId = id ?? autoId;
  return (
    <label className="toggle-row" htmlFor={inputId}>
      <span className="toggle-text">
        <span className="toggle-label">{label}</span>
        {description && <span className="toggle-description">{description}</span>}
      </span>
      <span className="toggle">
        <input id={inputId} type="checkbox" role="switch" checked={!!checked} onChange={(e) => onChange(e.target.checked)} />
        <span className="toggle-track" aria-hidden="true">
          <span className="toggle-thumb" />
        </span>
      </span>
    </label>
  );
}

export function ChoiceChips({ options, value, onChange, multiple = false, name }) {
  const isSelected = (option) => (multiple ? value.includes(option.value) : value === option.value);
  const toggle = (option) => {
    if (!multiple) {
      onChange(option.value);
      return;
    }
    onChange(isSelected(option) ? value.filter((v) => v !== option.value) : [...value, option.value]);
  };
  return (
    <div className="choice-chips" role={multiple ? "group" : "radiogroup"} aria-label={name}>
      {options.map((option) => (
        <button
          type="button"
          key={option.value}
          className={`choice-chip ${isSelected(option) ? "is-selected" : ""}`}
          role={multiple ? "checkbox" : "radio"}
          aria-checked={isSelected(option)}
          onClick={() => toggle(option)}
        >
          {option.icon && <Icon name={option.icon} size={16} />}
          {option.label}
        </button>
      ))}
    </div>
  );
}

export function SectionHeader({ icon, title, subtitle, tone = "brand", action, id }) {
  return (
    <div className="section-header">
      <div className={`section-icon tone-${tone}`}>
        <Icon name={icon} size={20} />
      </div>
      <div className="section-heading">
        <h2 id={id}>{title}</h2>
        {subtitle && <p>{subtitle}</p>}
      </div>
      {action && <div className="section-action">{action}</div>}
    </div>
  );
}
