import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";

/** Whether the role may change the business settings: admins always, others with the switch. */
export function useMayManageSettings(): boolean {
  const role = useGetSession().data?.currentTenant?.role;
  return role !== undefined && (role.admin || role.canManageSettings);
}
