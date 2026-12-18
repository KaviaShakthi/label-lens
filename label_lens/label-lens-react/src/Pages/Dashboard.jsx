import { useAsync } from "../lib/useAsync";
import { Link } from "react-router-dom";
import Icon from "../Components/Icon";
import ScanListItem from "../Components/ScanListItem";
import { EmptyState, ErrorState, Skeleton } from "../Components/ui";
import { useAuth } from "../context/AuthContext";
import { profileApi, scanApi } from "../Service/api";

const PROFILE_SECTIONS = [
  { label: "Allergies", keys: ["foodAllergies", "ingredientAllergies"] },
  { label: "Sensitivities", keys: ["skinSensitivities", "otherSensitivities"] },
  { label: "Diet", keys: ["dietaryPreferences", "dietaryRestrictions", "currentDietPlan"] },
  { label: "Ingredients to avoid", keys: ["avoidIngredients"] },
  { label: "Product preferences", keys: ["crueltyFree", "organic", "fragranceFree", "preferredIngredients", "otherPreferences"] },
];

function filled(profile, key) {
  const value = profile?.[key];
  return Array.isArray(value) ? value.length > 0 : value === true || (typeof value === "string" && value.trim() !== "");
}

async function loadDashboard() {
  const [scans, stats, profile] = await Promise.all([scanApi.list(), scanApi.stats(), profileApi.get()]);
  return { scans, stats, profile };
}

export default function Dashboard() {
  const { user } = useAuth();
  const resource = useAsync(loadDashboard);
  const state = {
    loading: resource.loading,
    error: resource.error,
    scans: resource.data?.scans ?? [],
    stats: resource.data?.stats ?? null,
    profile: resource.data?.profile ?? null,
  };
  const load = resource.reload;

  const completed = PROFILE_SECTIONS.filter((section) => section.keys.some((key) => filled(state.profile, key)));
  const firstName = (user?.displayName || "").split(" ")[0];
  const hour = new Date().getHours();
  const greeting = hour < 12 ? "Good morning" : hour < 18 ? "Good afternoon" : "Good evening";

  return (
    <div className="page">
      <header className="page-header">
        <div>
          <p className="eyebrow">{greeting}</p>
          <h1>{firstName ? `Hi, ${firstName}` : "Welcome back"}</h1>
        </div>
      </header>

      {state.error ? (
        <ErrorState error={state.error} onRetry={load} title="Couldn't load your dashboard" />
      ) : (
        <div className="dashboard-grid">
          <Link to="/scan" className="scan-cta">
            <span className="scan-cta-icon">
              <Icon name="scan" size={28} />
            </span>
            <span>
              <strong>Scan a product</strong>
              <span>Photograph a label or type the ingredients</span>
            </span>
            <Icon name="arrow-right" size={22} />
          </Link>

          <section className="card profile-progress" aria-labelledby="profile-progress-title">
            <div className="card-head">
              <h2 id="profile-progress-title">Your profile</h2>
              <Link to="/profile" className="text-link">
                Edit
              </Link>
            </div>
            {state.loading ? (
              <Skeleton height={10} />
            ) : (
              <>
                <div className="progress" role="progressbar" aria-valuemin={0} aria-valuemax={PROFILE_SECTIONS.length} aria-valuenow={completed.length}>
                  <span style={{ width: `${(completed.length / PROFILE_SECTIONS.length) * 100}%` }} />
                </div>
                <p className="muted small">
                  {completed.length === 0
                    ? "Add allergies and preferences so every scan is personalised to you."
                    : `${completed.length} of ${PROFILE_SECTIONS.length} sections added.`}
                </p>
                <ul className="profile-chips">
                  {PROFILE_SECTIONS.map((section) => {
                    const done = completed.includes(section);
                    return (
                      <li key={section.label} className={done ? "done" : ""}>
                        <Icon name={done ? "check-circle" : "plus"} size={14} /> {section.label}
                      </li>
                    );
                  })}
                </ul>
              </>
            )}
          </section>

          <section className="stats" aria-label="Scan statistics">
            {[
              { label: "Products scanned", value: state.stats?.totalScans, icon: "layers", tone: "brand" },
              { label: "Not suitable for you", value: state.stats?.notSuitable, icon: "x-circle", tone: "bad" },
              { label: "Need caution", value: state.stats?.caution, icon: "alert-triangle", tone: "warn" },
            ].map((stat) => (
              <div className="stat" key={stat.label}>
                <span className={`stat-icon tone-${stat.tone}`}>
                  <Icon name={stat.icon} size={18} />
                </span>
                <span className="stat-value">{state.loading ? <Skeleton height={24} width={36} /> : stat.value ?? 0}</span>
                <span className="stat-label">{stat.label}</span>
              </div>
            ))}
          </section>

          <section className="card recent" aria-labelledby="recent-title">
            <div className="card-head">
              <h2 id="recent-title">Recent scans</h2>
              {state.scans.length > 0 && (
                <Link to="/history" className="text-link">
                  View all
                </Link>
              )}
            </div>
            {state.loading ? (
              <div className="stack">
                <Skeleton height={64} />
                <Skeleton height={64} />
              </div>
            ) : state.scans.length === 0 ? (
              <EmptyState icon="scan" title="No scans yet" action={<Link className="btn btn-primary" to="/scan">Scan your first product</Link>}>
                Your analysed products will appear here.
              </EmptyState>
            ) : (
              <ul className="scan-list">
                {state.scans.slice(0, 4).map((scan) => (
                  <ScanListItem key={scan.id} scan={scan} />
                ))}
              </ul>
            )}
          </section>
        </div>
      )}
    </div>
  );
}
