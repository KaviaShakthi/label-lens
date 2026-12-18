import { Navigate, Outlet, useLocation } from "react-router-dom";
import { useAuth } from "../context/AuthContext";
import { Spinner } from "./ui";

function FullPageLoader() {
  return (
    <div className="full-loader">
      <Spinner size={28} label="Checking your session" />
    </div>
  );
}

export function RequireAuth() {
  const { status } = useAuth();
  const location = useLocation();
  if (status === "checking") return <FullPageLoader />;
  if (status !== "authenticated") {
    return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  }
  return <Outlet />;
}

/**
 * Sign-in and registration pages. Once a session exists this guard performs the
 * post-auth redirect itself (new accounts go to their profile, returning users
 * back to where they were heading), so there is no race with page navigation.
 */
export function GuestOnly() {
  const { status } = useAuth();
  const location = useLocation();
  if (status === "checking") return <FullPageLoader />;
  if (status === "authenticated") {
    if (location.pathname === "/register") {
      return <Navigate to="/profile" replace state={{ welcome: true }} />;
    }
    return <Navigate to={location.state?.from || "/dashboard"} replace />;
  }
  return <Outlet />;
}
