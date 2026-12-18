import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";
import { authApi } from "../Service/api";

const AuthContext = createContext(null);

/**
 * Session state. The session itself is an HttpOnly cookie managed by the server;
 * the app only keeps the signed-in user's public details in memory.
 */
export function AuthProvider({ children }) {
  const [user, setUser] = useState(null);
  const [status, setStatus] = useState("checking");

  useEffect(() => {
    let active = true;
    authApi.me().then(
      (me) => {
        if (!active) return;
        setUser(me);
        setStatus("authenticated");
      },
      () => {
        if (!active) return;
        setUser(null);
        setStatus("anonymous");
      },
    );
    return () => {
      active = false;
    };
  }, []);

  /** Accepts a SessionResponse ({ user, expiresAt }) or null to sign out locally. */
  const applySession = useCallback((session) => {
    setUser(session?.user ?? null);
    setStatus(session?.user ? "authenticated" : "anonymous");
  }, []);

  useEffect(() => {
    const onUnauthorized = () => applySession(null);
    window.addEventListener("labellens:unauthorized", onUnauthorized);
    return () => window.removeEventListener("labellens:unauthorized", onUnauthorized);
  }, [applySession]);

  const login = useCallback(async (email, password) => applySession(await authApi.login({ email, password })), [applySession]);

  const register = useCallback(
    async (displayName, email, password) => applySession(await authApi.register({ displayName, email, password })),
    [applySession],
  );

  const logout = useCallback(async () => {
    try {
      await authApi.logout();
    } catch {
      // The local state is cleared regardless; the server cookie expires on its own.
    }
    applySession(null);
  }, [applySession]);

  const updateUser = useCallback((next) => setUser(next), []);

  const value = useMemo(
    () => ({ user, status, login, register, logout, updateUser, applySession }),
    [user, status, login, register, logout, updateUser, applySession],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

// eslint-disable-next-line react-refresh/only-export-components
export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error("useAuth must be used inside AuthProvider");
  }
  return context;
}
