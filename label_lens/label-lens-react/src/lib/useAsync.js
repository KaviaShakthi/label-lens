import { useCallback, useEffect, useState } from "react";

/**
 * Loads data with explicit loading / error / success states.
 * `fetcher` must be stable (module function or useCallback). State is only
 * updated from promise callbacks, and stale responses are ignored.
 */
export function useAsync(fetcher) {
  const [state, setState] = useState({ status: "loading", data: undefined, error: null });
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let active = true;
    fetcher().then(
      (data) => active && setState({ status: "success", data, error: null }),
      (error) => active && setState((current) => ({ ...current, status: "error", error })),
    );
    return () => {
      active = false;
    };
  }, [fetcher, attempt]);

  const reload = useCallback(() => {
    setState((current) => ({ ...current, status: "loading", error: null }));
    setAttempt((value) => value + 1);
  }, []);

  const setData = useCallback(
    (updater) => setState((current) => ({ ...current, data: typeof updater === "function" ? updater(current.data) : updater })),
    [],
  );

  return { ...state, loading: state.status === "loading", reload, setData };
}
