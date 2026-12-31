import { Outlet } from "react-router";
import type { Permission } from "../../api/generated/model";
import { NoAccessPage } from "../pages/NoAccessPage";
import { useMay } from "./useMay";

/**
 * Pages behind this need a feature block of the role; without it they show the no-access page. Used in routes.tsx
 * behind RequireTenant, so the session is loaded. The server checks again on every request.
 */
export function RequirePermission({ permission }: { permission: Permission }) {
  const may = useMay();
  return may(permission) ? <Outlet /> : <NoAccessPage />;
}
