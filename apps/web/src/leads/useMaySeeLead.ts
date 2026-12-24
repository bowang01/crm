import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import type { LeadResponse } from "../api/generated/model";

/**
 * Whether the member may still open a lead (or project) after it was created or handed over: one given to
 * a colleague outside the member's scope cannot be opened by them. While the session is still loading it
 * counts as visible; the server has the last word anyway.
 */
export function useMaySeeLead(): (lead: Pick<LeadResponse, "owner" | "team">) => boolean {
  const session = useGetSession().data;
  const role = session?.currentTenant?.role;
  const team = session?.currentTenant?.team;
  const me = session?.user;
  return (lead) =>
    role === undefined ||
    role.scope === "ALL" ||
    lead.owner?.id === me?.id ||
    (role.scope === "TEAM" && team !== undefined && lead.team?.id === team.id);
}
