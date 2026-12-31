import type { Permission, Role } from "../../api/generated/model";

/**
 * Whether the role opens this feature block: admins always, other roles when they have the permission. The same rule
 * as CurrentMember.may on the server, which is what really decides; this only shows or hides things.
 */
export function mayDo(role: Role | undefined, permission: Permission): boolean {
  return role !== undefined && (role.admin || role.permissions.includes(permission));
}

/** What a role gives, as far as giving it to somebody else is concerned. */
export interface RoleReach {
  admin: boolean;
  scope: "OWN" | "TEAM" | "ALL";
  createScope: "OWN" | "TEAM" | "ALL";
  handOverScope: "NONE" | "TEAM" | "ALL";
  permissions: Permission[];
}

/** Narrow to wide: OWN < TEAM < ALL for the scopes, NONE < TEAM < ALL for hand-over. */
const WIDTH = { NONE: 0, OWN: 0, TEAM: 1, ALL: 2 } as const;

/**
 * Whether the role gives nothing beyond the actor's own: not Admin, no permission the actor lacks, no wider scope.
 * Admins may give any role. The same rule as RoleChangeRule.within on the server.
 */
export function roleWithin(actor: Role | undefined, role: RoleReach): boolean {
  if (actor === undefined) return false;
  if (actor.admin) return true;
  return (
    !role.admin &&
    role.permissions.every((permission) => actor.permissions.includes(permission)) &&
    WIDTH[role.scope] <= WIDTH[actor.scope] &&
    WIDTH[role.createScope] <= WIDTH[actor.createScope] &&
    WIDTH[role.handOverScope] <= WIDTH[actor.handOverScope]
  );
}

/** Whether the role may hand records over to anybody at all; to whom is the server's handOverScope rule. */
export function mayHandOverAny(role: Role | undefined): boolean {
  return role !== undefined && (role.admin || role.handOverScope !== "NONE");
}
