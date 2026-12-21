import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";

/** Whether the role may use campaigns and segments: admins always, others with the switch. */
export function useMayUseCampaigns(): boolean {
  const role = useGetSession().data?.currentTenant?.role;
  return role !== undefined && (role.admin || role.canUseCampaigns);
}
