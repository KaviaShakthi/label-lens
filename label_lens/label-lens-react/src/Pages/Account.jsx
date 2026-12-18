import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { Alert, Button, Field, SectionHeader } from "../Components/ui";
import { useAuth } from "../context/AuthContext";
import { formatDate } from "../lib/format";
import { accountApi, scanApi } from "../Service/api";

export default function Account() {
  const { user, updateUser, applySession, logout } = useAuth();
  const navigate = useNavigate();

  const [name, setName] = useState(user?.displayName ?? "");
  const [nameState, setNameState] = useState({ loading: false, message: null, tone: "good" });

  const [passwords, setPasswords] = useState({ current: "", next: "" });
  const [passwordState, setPasswordState] = useState({ loading: false, message: null, tone: "good" });

  const [deletePassword, setDeletePassword] = useState("");
  const [dangerState, setDangerState] = useState({ loading: null, message: null, tone: "good" });

  const saveName = async (event) => {
    event.preventDefault();
    setNameState({ loading: true, message: null });
    try {
      const updated = await accountApi.update({ displayName: name.trim() });
      updateUser(updated);
      setNameState({ loading: false, message: "Name updated.", tone: "good" });
    } catch (error) {
      setNameState({ loading: false, message: error.message, tone: "bad" });
    }
  };

  const changePassword = async (event) => {
    event.preventDefault();
    setPasswordState({ loading: true, message: null });
    try {
      const session = await accountApi.changePassword({ currentPassword: passwords.current, newPassword: passwords.next });
      applySession(session);
      setPasswords({ current: "", next: "" });
      setPasswordState({ loading: false, message: "Password changed. Other devices have been signed out.", tone: "good" });
    } catch (error) {
      setPasswordState({ loading: false, message: error.message, tone: "bad" });
    }
  };

  const run = async (key, action, confirmText) => {
    if (confirmText && !window.confirm(confirmText)) return;
    setDangerState({ loading: key, message: null });
    try {
      await action();
    } catch (error) {
      setDangerState({ loading: null, message: error.message, tone: "bad" });
    }
  };

  return (
    <div className="page narrow">
      <header className="page-header">
        <div>
          <p className="eyebrow">Account</p>
          <h1>Account settings</h1>
        </div>
      </header>

      <section className="card form-card">
        <SectionHeader icon="user" title="Account details" subtitle={`${user?.email} · Member since ${formatDate(user?.createdAt, false)}`} />
        <form className="form" onSubmit={saveName}>
          {nameState.message && <Alert tone={nameState.tone}>{nameState.message}</Alert>}
          <Field label="Display name" htmlFor="acc-name">
            <input id="acc-name" className="input" value={name} maxLength={80} onChange={(e) => setName(e.target.value)} />
          </Field>
          <div className="form-actions">
            <Button type="submit" loading={nameState.loading}>Save name</Button>
          </div>
        </form>
      </section>

      <section className="card form-card">
        <SectionHeader icon="lock" title="Password" subtitle="Changing your password signs you out on other devices." />
        <form className="form" onSubmit={changePassword}>
          {passwordState.message && <Alert tone={passwordState.tone}>{passwordState.message}</Alert>}
          <Field label="Current password" htmlFor="acc-current">
            <input id="acc-current" className="input" type="password" autoComplete="current-password" value={passwords.current} onChange={(e) => setPasswords((p) => ({ ...p, current: e.target.value }))} required />
          </Field>
          <Field label="New password" htmlFor="acc-new" hint="At least 8 characters with a letter and a number.">
            <input id="acc-new" className="input" type="password" autoComplete="new-password" value={passwords.next} onChange={(e) => setPasswords((p) => ({ ...p, next: e.target.value }))} required />
          </Field>
          <div className="form-actions">
            <Button type="submit" loading={passwordState.loading} disabled={!passwords.current || !passwords.next}>Change password</Button>
          </div>
        </form>
      </section>

      <section className="card form-card">
        <SectionHeader icon="shield" title="Sessions & data" subtitle="Manage where you're signed in and what's stored." />
        {dangerState.message && <Alert tone={dangerState.tone}>{dangerState.message}</Alert>}
        <div className="settings-rows">
          <div className="settings-row">
            <div>
              <strong>Sign out</strong>
              <p className="muted small">Sign out on this device.</p>
            </div>
            <Button variant="secondary" icon="logout" onClick={async () => { await logout(); navigate("/"); }}>Sign out</Button>
          </div>
          <div className="settings-row">
            <div>
              <strong>Sign out everywhere</strong>
              <p className="muted small">Ends every session, including this one.</p>
            </div>
            <Button
              variant="secondary"
              loading={dangerState.loading === "all"}
              onClick={() => run("all", async () => { await accountApi.logoutEverywhere(); applySession(null); navigate("/login"); })}
            >
              Sign out everywhere
            </Button>
          </div>
          <div className="settings-row">
            <div>
              <strong>Clear scan history</strong>
              <p className="muted small">Permanently deletes all saved scans and photos.</p>
            </div>
            <Button
              variant="danger-ghost"
              icon="trash"
              loading={dangerState.loading === "history"}
              onClick={() =>
                run("history", async () => {
                  await scanApi.clear();
                  setDangerState({ loading: null, message: "Scan history cleared.", tone: "good" });
                }, "Delete your entire scan history? This can't be undone.")
              }
            >
              Clear history
            </Button>
          </div>
        </div>
      </section>

      <section className="card form-card danger-zone">
        <SectionHeader icon="trash" tone="bad" title="Delete account" subtitle="Permanently deletes your account, profile and scan history." />
        <form
          className="form"
          onSubmit={(event) => {
            event.preventDefault();
            run("delete", async () => {
              await accountApi.remove(deletePassword);
              applySession(null);
              navigate("/", { replace: true });
            }, "Permanently delete your Label Lens account and all of its data?");
          }}
        >
          <Field label="Confirm with your password" htmlFor="acc-delete">
            <input id="acc-delete" className="input" type="password" autoComplete="current-password" value={deletePassword} onChange={(e) => setDeletePassword(e.target.value)} />
          </Field>
          <div className="form-actions">
            <Button type="submit" variant="danger" loading={dangerState.loading === "delete"} disabled={!deletePassword}>Delete my account</Button>
          </div>
        </form>
      </section>
    </div>
  );
}
