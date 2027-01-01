import { useCallback } from "react";
import { useGetSession } from "../../api/generated/endpoints/session-controller/session-controller";
import type { Permission } from "../../api/generated/model";
import { mayDo, mayHandOverAny, type RoleReach, roleWithin } from "./permissions";

/**
 * Asks the role of the current business about feature blocks: `const may = useMay(); may(Permission.USE_POOL)`.
 * The only way components check permissions (docs/frontend-conventions.md).
 */
export function useMay(): (permission: Permission) => boolean {
  const role = useGetSession().data?.currentTenant?.role;
  return useCallback((permission: Permission) => mayDo(role, permission), [role]);
}

/** Whether the member may give this role to somebody, or take it from them: only roles within their own. */
export function useMayGiveRole(): (role: RoleReach) => boolean {
  const actor = useGetSession().data?.currentTenant?.role;
  return useCallback((role: RoleReach) => roleWithin(actor, role), [actor]);
}

/** Whether the hand-over buttons show: the role hands records over to somebody. */
export function useMayHandOver(): boolean {
  return mayHandOverAny(useGetSession().data?.currentTenant?.role);
}

/**
 * Whether the current business is the public demo (docs/adr/0024): uploads, integrations and member changes are off
 * there, so their buttons hide. The server refuses them anyway.
 */
export function useIsDemo(): boolean {
  return useGetSession().data?.currentTenant?.demo === true;
}

/** Whether the member has the fixed Admin role, for what only admins do (roles, privacy requests). */
export function useIsAdmin(): boolean {
  return useGetSession().data?.currentTenant?.role.admin === true;
}
