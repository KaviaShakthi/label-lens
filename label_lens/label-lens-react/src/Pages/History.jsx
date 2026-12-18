import { useMemo, useState } from "react";
import { Link } from "react-router-dom";
import Icon from "../Components/Icon";
import ScanListItem from "../Components/ScanListItem";
import { Alert, Button, ChoiceChips, EmptyState, ErrorState, Skeleton } from "../Components/ui";
import { useAsync } from "../lib/useAsync";
import { scanApi } from "../Service/api";

const FILTERS = [
  { value: "all", label: "All" },
  { value: "not_suitable", label: "Not suitable" },
  { value: "caution", label: "Caution" },
  { value: "suitable", label: "Suitable" },
  { value: "insufficient_information", label: "Not enough info" },
];

export default function History() {
  const { data, loading, error, reload: load, setData: setScans } = useAsync(scanApi.list);
  const scans = useMemo(() => data ?? [], [data]);
  const [actionError, setActionError] = useState(null);
  const [query, setQuery] = useState("");
  const [filter, setFilter] = useState("all");

  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    return scans.filter(
      (scan) =>
        (filter === "all" || scan.suitabilityStatus === filter) &&
        (!q || scan.productName.toLowerCase().includes(q) || scan.categoryLabel.toLowerCase().includes(q)),
    );
  }, [scans, query, filter]);

  const remove = async (scan) => {
    if (!window.confirm(`Delete “${scan.productName}” from your history?`)) return;
    setActionError(null);
    try {
      await scanApi.remove(scan.id);
      setScans((list) => (list ?? []).filter((item) => item.id !== scan.id));
    } catch (err) {
      setActionError(err.message);
    }
  };

  const clearAll = async () => {
    if (!window.confirm("Delete your entire scan history? This can't be undone.")) return;
    setActionError(null);
    try {
      await scanApi.clear();
      setScans([]);
    } catch (err) {
      setActionError(err.message);
    }
  };

  return (
    <div className="page">
      <header className="page-header">
        <div>
          <p className="eyebrow">Scan history</p>
          <h1>Your products</h1>
        </div>
        {scans.length > 0 && (
          <Button variant="ghost" icon="trash" onClick={clearAll}>
            Clear all
          </Button>
        )}
      </header>

      {actionError && <Alert tone="bad" onDismiss={() => setActionError(null)}>{actionError}</Alert>}

      {error ? (
        <ErrorState error={error} onRetry={load} title="Couldn't load your history" />
      ) : loading ? (
        <div className="stack">
          {[0, 1, 2].map((i) => (
            <Skeleton key={i} height={84} radius={16} />
          ))}
        </div>
      ) : scans.length === 0 ? (
        <EmptyState icon="history" title="No scans yet" action={<Link className="btn btn-primary" to="/scan">Scan a product</Link>}>
          Every product you analyse is saved here, privately to your account.
        </EmptyState>
      ) : (
        <>
          <div className="toolbar">
            <label className="search-box">
              <Icon name="search" size={18} />
              <span className="sr-only">Search scans</span>
              <input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Search by name or category" />
            </label>
            <ChoiceChips options={FILTERS} value={filter} onChange={setFilter} name="Filter by result" />
          </div>
          {visible.length === 0 ? (
            <EmptyState icon="filter" title="No matching scans">Try a different search or filter.</EmptyState>
          ) : (
            <ul className="scan-list">
              {visible.map((scan) => (
                <ScanListItem key={scan.id} scan={scan} onDelete={remove} />
              ))}
            </ul>
          )}
        </>
      )}
    </div>
  );
}
