import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";

/** Whether the role may use the pool: admins always, others with the switch. */
export function useMayUsePool(): boolean {
  const role = useGetSession().data?.currentTenant?.role;
  return role !== undefined && (role.admin || role.canUsePool);
}
