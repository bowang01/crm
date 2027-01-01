import {
  type ManagedMemberResponse,
  Permission,
  type RoleResponse,
  type UpdateRoleRequest,
} from "../api/generated/model";

/** The feature blocks in the order the matrix shows them. */
export const PERMISSIONS: Permission[] = Object.values(Permission);

/** The whole role as the update sends it, with the changed fields on top. */
export function roleUpdate(
  role: RoleResponse,
  change: Partial<UpdateRoleRequest>,
): UpdateRoleRequest {
  return {
    name: role.name,
    scope: role.scope,
    createScope: role.createScope,
    handOverScope: role.handOverScope,
    permissions: role.permissions,
    version: role.version,
    ...change,
  };
}

/** The permissions with one switched on or off, kept in the matrix order. */
export function withPermission(
  permissions: Permission[],
  permission: Permission,
  on: boolean,
): Permission[] {
  return PERMISSIONS.filter((p) => (p === permission ? on : permissions.includes(p)));
}

/** A role that works with the records of a team; a member without a team then sees only their own. */
export function needsTeam(
  role: Pick<RoleResponse, "scope" | "createScope" | "handOverScope">,
): boolean {
  return role.scope === "TEAM" || role.createScope === "TEAM" || role.handOverScope === "TEAM";
}

/**
 * Whose role the member may change, as the server's RoleChangeRule: an admin anybody's active one; others not their
 * own, and only when the member's role now is within their own (`mayGive`). Unknown role: no.
 */
export function mayChangeRoleOf(
  actor: { userId: string; admin: boolean },
  member: Pick<ManagedMemberResponse, "id" | "status">,
  currentRole: RoleResponse | undefined,
  mayGive: (role: RoleResponse) => boolean,
): boolean {
  if (member.status !== "ACTIVE") return false;
  if (actor.admin) return true;
  return member.id !== actor.userId && currentRole !== undefined && mayGive(currentRole);
}

/**
 * Whose invitation the member may resend or cancel, as the server's RoleChangeRule.checkInvitation: one not accepted
 * yet, with a role within their own (`mayGive`; admins may give every role). Unknown role: no.
 */
export function mayHandleInvitationOf(
  member: Pick<ManagedMemberResponse, "status">,
  currentRole: RoleResponse | undefined,
  mayGive: (role: RoleResponse) => boolean,
): boolean {
  return member.status === "INVITED" && currentRole !== undefined && mayGive(currentRole);
}

/**
 * Whose team the member may change, as the server's RoleChangeRule.checkMemberChange: an admin anybody's; others not
 * their own, and only when the member's role is within their own. Any status. Unknown role: no.
 */
export function mayChangeTeamOf(
  actor: { userId: string; admin: boolean },
  member: Pick<ManagedMemberResponse, "id">,
  currentRole: RoleResponse | undefined,
  mayGive: (role: RoleResponse) => boolean,
): boolean {
  if (actor.admin) return true;
  return member.id !== actor.userId && currentRole !== undefined && mayGive(currentRole);
}

/** Whom the member may deactivate (docs/adr/0023): an active member other than themselves, as for the team. */
export function mayDeactivate(
  actor: { userId: string; admin: boolean },
  member: Pick<ManagedMemberResponse, "id" | "status">,
  currentRole: RoleResponse | undefined,
  mayGive: (role: RoleResponse) => boolean,
): boolean {
  return (
    member.status === "ACTIVE" &&
    member.id !== actor.userId &&
    mayChangeTeamOf(actor, member, currentRole, mayGive)
  );
}

/** Whom the member may bring back: a deactivated member, as for the team. */
export function mayReactivate(
  actor: { userId: string; admin: boolean },
  member: Pick<ManagedMemberResponse, "id" | "status">,
  currentRole: RoleResponse | undefined,
  mayGive: (role: RoleResponse) => boolean,
): boolean {
  return member.status === "INACTIVE" && mayChangeTeamOf(actor, member, currentRole, mayGive);
}

/** The roles a member may give: those within their own, so Admin only for admins. */
export function roleChoices(
  roles: RoleResponse[],
  mayGive: (role: RoleResponse) => boolean,
): RoleResponse[] {
  return roles.filter(mayGive);
}
