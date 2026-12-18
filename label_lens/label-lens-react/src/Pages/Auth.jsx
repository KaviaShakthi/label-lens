import { useState } from "react";
import { Link } from "react-router-dom";
import Icon from "../Components/Icon";
import { Alert, Button, Field } from "../Components/ui";
import { useAuth } from "../context/AuthContext";

function AuthShell({ title, subtitle, children, footer }) {
  return (
    <div className="auth-page">
      <aside className="auth-aside" aria-hidden="true">
        <div className="auth-aside-inner">
          <Icon name="shield-check" size={32} />
          <h2>Clear answers about the products you use.</h2>
          <ul>
            <li><Icon name="check" size={16} /> Personalised to your allergies and preferences</li>
            <li><Icon name="check" size={16} /> Evidence-checked AI analysis</li>
            <li><Icon name="check" size={16} /> Your scan history, private to you</li>
          </ul>
        </div>
      </aside>
      <section className="auth-card">
        <h1>{title}</h1>
        <p className="muted">{subtitle}</p>
        {children}
        <p className="auth-footer">{footer}</p>
      </section>
    </div>
  );
}

function PasswordInput({ id, value, onChange, autoComplete, invalid }) {
  const [visible, setVisible] = useState(false);
  return (
    <div className="input-with-action">
      <input
        id={id}
        className="input"
        type={visible ? "text" : "password"}
        value={value}
        onChange={(e) => onChange(e.target.value)}
        autoComplete={autoComplete}
        aria-invalid={invalid || undefined}
        required
      />
      <button type="button" className="input-action" onClick={() => setVisible((v) => !v)} aria-label={visible ? "Hide password" : "Show password"}>
        <Icon name={visible ? "eye-off" : "eye"} size={18} />
      </button>
    </div>
  );
}

export function Login() {
  const { login } = useAuth();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState(null);
  const [loading, setLoading] = useState(false);

  const submit = async (event) => {
    event.preventDefault();
    setError(null);
    if (!email.trim() || !password) {
      setError("Enter your email and password.");
      return;
    }
    setLoading(true);
    try {
      await login(email.trim(), password);
      // GuestOnly redirects to location.state.from or the dashboard.
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  };

  return (
    <AuthShell
      title="Welcome back"
      subtitle="Sign in to scan products and see your history."
      footer={<>New to Label Lens? <Link to="/register">Create an account</Link></>}
    >
      <form className="form" onSubmit={submit} noValidate>
        {error && <Alert tone="bad">{error}</Alert>}
        <Field label="Email" htmlFor="login-email">
          <input id="login-email" className="input" type="email" autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)} required />
        </Field>
        <Field label="Password" htmlFor="login-password">
          <PasswordInput id="login-password" value={password} onChange={setPassword} autoComplete="current-password" />
        </Field>
        <Button type="submit" size="lg" loading={loading} className="btn-block">
          Sign in
        </Button>
      </form>
    </AuthShell>
  );
}

export function Register() {
  const { register } = useAuth();
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [errors, setErrors] = useState({});
  const [error, setError] = useState(null);
  const [loading, setLoading] = useState(false);

  const passwordChecks = [
    { ok: password.length >= 8, label: "8+ characters" },
    { ok: /[a-z]/i.test(password), label: "A letter" },
    { ok: /\d/.test(password), label: "A number" },
  ];

  const submit = async (event) => {
    event.preventDefault();
    const next = {};
    if (!/^\S+@\S+\.\S+$/.test(email.trim())) next.email = "Enter a valid email address.";
    if (!passwordChecks.every((check) => check.ok)) next.password = "Use at least 8 characters with a letter and a number.";
    setErrors(next);
    setError(null);
    if (Object.keys(next).length) return;
    setLoading(true);
    try {
      await register(name.trim(), email.trim(), password);
      // GuestOnly redirects new accounts to their profile.
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  };

  return (
    <AuthShell
      title="Create your account"
      subtitle="Free and private. You can add preferences after signing up."
      footer={<>Already have an account? <Link to="/login">Sign in</Link></>}
    >
      <form className="form" onSubmit={submit} noValidate>
        {error && <Alert tone="bad">{error}</Alert>}
        <Field label="Name" htmlFor="reg-name" optional>
          <input id="reg-name" className="input" autoComplete="given-name" value={name} maxLength={80} onChange={(e) => setName(e.target.value)} />
        </Field>
        <Field label="Email" htmlFor="reg-email" error={errors.email}>
          <input id="reg-email" className="input" type="email" autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)} aria-invalid={!!errors.email || undefined} required />
        </Field>
        <Field label="Password" htmlFor="reg-password" error={errors.password}>
          <PasswordInput id="reg-password" value={password} onChange={setPassword} autoComplete="new-password" invalid={!!errors.password} />
        </Field>
        <ul className="password-checks" aria-label="Password requirements">
          {passwordChecks.map((check) => (
            <li key={check.label} className={check.ok ? "ok" : ""}>
              <Icon name={check.ok ? "check-circle" : "help-circle"} size={14} /> {check.label}
            </li>
          ))}
        </ul>
        <Button type="submit" size="lg" loading={loading} className="btn-block">
          Create account
        </Button>
        <p className="fine-print">
          Label Lens provides general information, not medical advice. Health details you add are optional.
        </p>
      </form>
    </AuthShell>
  );
}
