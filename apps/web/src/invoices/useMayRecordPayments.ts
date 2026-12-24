import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";

/** Whether the role may record payments of customers: admins always, others with the switch. */
export function useMayRecordPayments(): boolean {
  const role = useGetSession().data?.currentTenant?.role;
  return role !== undefined && (role.admin || role.canRecordPayments);
}
