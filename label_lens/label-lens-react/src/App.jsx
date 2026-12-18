import { Route, Routes } from "react-router-dom";
import { AppLayout, PublicLayout } from "./Components/AppLayout";
import { GuestOnly, RequireAuth } from "./Components/RouteGuards";
import Account from "./Pages/Account";
import Dashboard from "./Pages/Dashboard";
import History from "./Pages/History";
import Landing from "./Pages/Landing";
import { Login, Register } from "./Pages/Auth";
import NotFound from "./Pages/NotFound";
import Profile from "./Pages/Profile";
import Results from "./Pages/Results";
import Scan from "./Pages/Scan";

export default function App() {
  return (
    <Routes>
      <Route element={<PublicLayout />}>
        <Route path="/" element={<Landing />} />
        <Route element={<GuestOnly />}>
          <Route path="/login" element={<Login />} />
          <Route path="/register" element={<Register />} />
        </Route>
      </Route>
      <Route element={<RequireAuth />}>
        <Route element={<AppLayout />}>
          <Route path="/dashboard" element={<Dashboard />} />
          <Route path="/scan" element={<Scan />} />
          <Route path="/scans/:id" element={<Results />} />
          <Route path="/history" element={<History />} />
          <Route path="/profile" element={<Profile />} />
          <Route path="/account" element={<Account />} />
        </Route>
      </Route>
      <Route element={<PublicLayout />}>
        <Route path="*" element={<NotFound />} />
      </Route>
    </Routes>
  );
}
