import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";

/** Whether the role may make invoices in Xero: admins always, others with the switch. */
export function useMayCreateInvoices(): boolean {
  const role = useGetSession().data?.currentTenant?.role;
  return role !== undefined && (role.admin || role.canCreateInvoices);
}
