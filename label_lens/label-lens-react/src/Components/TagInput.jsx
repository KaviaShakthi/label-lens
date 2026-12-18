import { useId, useState } from "react";
import Icon from "./Icon";

/**
 * Editable list of short items (add with Enter or comma, remove with ×),
 * with optional one-tap suggestions.
 */
export default function TagInput({ label, values, onChange, placeholder, suggestions = [], max = 30, hint }) {
  const [draft, setDraft] = useState("");
  const id = useId();

  const add = (raw) => {
    const items = raw
      .split(/[,\n]/)
      .map((item) => item.trim())
      .filter(Boolean);
    if (!items.length) return;
    const next = [...values];
    for (const item of items) {
      if (next.length >= max) break;
      if (!next.some((existing) => existing.toLowerCase() === item.toLowerCase())) {
        next.push(item.slice(0, 80));
      }
    }
    onChange(next);
    setDraft("");
  };

  const remove = (item) => onChange(values.filter((value) => value !== item));
  const available = suggestions.filter((s) => !values.some((v) => v.toLowerCase() === s.toLowerCase()));

  return (
    <div className="tag-input">
      <label className="field-label" htmlFor={id}>
        {label}
      </label>
      <div className="tag-box">
        {values.map((item) => (
          <span className="tag" key={item}>
            {item}
            <button type="button" onClick={() => remove(item)} aria-label={`Remove ${item}`}>
              <Icon name="x" size={13} strokeWidth={2.4} />
            </button>
          </span>
        ))}
        <input
          id={id}
          value={draft}
          placeholder={values.length ? "Add more…" : placeholder}
          onChange={(event) => {
            const value = event.target.value;
            if (value.includes(",")) {
              add(value);
            } else {
              setDraft(value);
            }
          }}
          onKeyDown={(event) => {
            if (event.key === "Enter") {
              event.preventDefault();
              add(draft);
            } else if (event.key === "Backspace" && !draft && values.length) {
              remove(values[values.length - 1]);
            }
          }}
          onBlur={() => draft.trim() && add(draft)}
        />
      </div>
      {hint && <span className="field-hint">{hint}</span>}
      {available.length > 0 && (
        <div className="suggestions" aria-label={`Suggestions for ${label}`}>
          {available.slice(0, 10).map((suggestion) => (
            <button type="button" key={suggestion} className="suggestion" onClick={() => add(suggestion)}>
              <Icon name="plus" size={13} strokeWidth={2.4} />
              {suggestion}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
