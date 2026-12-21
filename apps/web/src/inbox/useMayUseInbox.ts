import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";

/** Whether the role may use the inbox: admins always, others with the switch. */
export function useMayUseInbox(): boolean {
  const role = useGetSession().data?.currentTenant?.role;
  return role !== undefined && (role.admin || role.canUseInbox);
}
