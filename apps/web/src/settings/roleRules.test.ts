import { describe, expect, it } from "vitest";
import type { ManagedMemberResponse, RoleResponse } from "../api/generated/model";
import {
  mayChangeRoleOf,
  mayChangeTeamOf,
  mayDeactivate,
  mayHandleInvitationOf,
  mayReactivate,
  needsTeam,
  roleChoices,
  roleUpdate,
  withPermission,
} from "./roleRules";

const role = (change: Partial<RoleResponse> = {}): RoleResponse => ({
  id: "r-1",
  name: "Sales rep",
  admin: false,
  scope: "OWN",
  createScope: "OWN",
  handOverScope: "NONE",
  permissions: ["USE_POOL"],
  memberCount: 0,
  version: 3,
  ...change,
});
const member = (change: Partial<ManagedMemberResponse> = {}) => ({
  id: "u-2",
  admin: false,
  status: "ACTIVE" as const,
  ...change,
});

describe("role update", () => {
  it("sends the whole role with the change and the version it was read at", () => {
    expect(roleUpdate(role(), { scope: "TEAM" })).toEqual({
      name: "Sales rep",
      scope: "TEAM",
      createScope: "OWN",
      handOverScope: "NONE",
      permissions: ["USE_POOL"],
      version: 3,
    });
  });

  it("switches one permission and keeps the matrix order", () => {
    expect(withPermission(["USE_CAMPAIGNS"], "USE_POOL", true)).toEqual([
      "USE_POOL",
      "USE_CAMPAIGNS",
    ]);
    expect(withPermission(["USE_POOL", "USE_CAMPAIGNS"], "USE_POOL", false)).toEqual([
      "USE_CAMPAIGNS",
    ]);
  });
});

describe("team hint", () => {
  it("is needed when any scope works with a team", () => {
    expect(needsTeam(role())).toBe(false);
    expect(needsTeam(role({ handOverScope: "TEAM" }))).toBe(true);
  });
});

describe("who may change a role", () => {
  const admin = { userId: "u-1", admin: true };
  const manager = { userId: "u-1", admin: false };
  const salesRep = role();
  const officeManager = role({ id: "r-2", scope: "ALL" });
  // Stands for roleWithin with the manager's own role: Sales rep is within it, Office manager is not
  const mayGive = (given: RoleResponse) => given.id === salesRep.id;

  it("lets an admin change anybody active, themselves too", () => {
    expect(mayChangeRoleOf(admin, member({ id: "u-1" }), officeManager, () => false)).toBe(true);
  });

  it("keeps others to members whose role is within their own, never their own", () => {
    expect(mayChangeRoleOf(manager, member(), salesRep, mayGive)).toBe(true);
    expect(mayChangeRoleOf(manager, member(), officeManager, mayGive)).toBe(false);
    expect(mayChangeRoleOf(manager, member({ id: "u-1" }), salesRep, mayGive)).toBe(false);
    expect(mayChangeRoleOf(manager, member(), undefined, mayGive)).toBe(false);
  });

  it("leaves deactivated members alone", () => {
    expect(mayChangeRoleOf(admin, member({ status: "INACTIVE" }), salesRep, mayGive)).toBe(false);
  });

  it("offers only the roles the member may give", () => {
    expect(roleChoices([officeManager, salesRep], mayGive)).toEqual([salesRep]);
  });

  it("lets nobody change the role of an invitation; it is resent or cancelled instead", () => {
    expect(mayChangeRoleOf(admin, member({ status: "INVITED" }), salesRep, mayGive)).toBe(false);
  });
});

describe("who may resend or cancel an invitation", () => {
  const salesRep = role();
  const officeManager = role({ id: "r-2", scope: "ALL" });
  const mayGive = (given: RoleResponse) => given.id === salesRep.id;

  it("allows it for an invitation with a role within one's own", () => {
    expect(mayHandleInvitationOf(member({ status: "INVITED" }), salesRep, mayGive)).toBe(true);
    expect(mayHandleInvitationOf(member({ status: "INVITED" }), officeManager, mayGive)).toBe(
      false,
    );
    expect(mayHandleInvitationOf(member({ status: "INVITED" }), undefined, mayGive)).toBe(false);
  });

  it("never for somebody who already accepted", () => {
    expect(mayHandleInvitationOf(member(), salesRep, () => true)).toBe(false);
    expect(mayHandleInvitationOf(member({ status: "INACTIVE" }), salesRep, () => true)).toBe(false);
  });
});

describe("who may change a team, deactivate or bring back", () => {
  const admin = { userId: "u-1", admin: true };
  const manager = { userId: "u-1", admin: false };
  const salesRep = role();
  const officeManager = role({ id: "r-2", scope: "ALL" });
  const mayGive = (given: RoleResponse) => given.id === salesRep.id;

  it("lets an admin change anybody's team, their own too", () => {
    expect(mayChangeTeamOf(admin, member({ id: "u-1" }), officeManager, () => false)).toBe(true);
  });

  it("keeps others to members whose role is within their own, never their own team", () => {
    expect(mayChangeTeamOf(manager, member(), salesRep, mayGive)).toBe(true);
    expect(mayChangeTeamOf(manager, member(), officeManager, mayGive)).toBe(false);
    expect(mayChangeTeamOf(manager, member({ id: "u-1" }), salesRep, mayGive)).toBe(false);
  });

  it("deactivates only active members, never oneself, not even an admin", () => {
    expect(mayDeactivate(admin, member(), officeManager, mayGive)).toBe(true);
    expect(mayDeactivate(admin, member({ id: "u-1" }), officeManager, mayGive)).toBe(false);
    expect(mayDeactivate(admin, member({ status: "INVITED" }), salesRep, mayGive)).toBe(false);
    expect(mayDeactivate(manager, member(), officeManager, mayGive)).toBe(false);
  });

  it("brings back only deactivated members", () => {
    expect(mayReactivate(manager, member({ status: "INACTIVE" }), salesRep, mayGive)).toBe(true);
    expect(mayReactivate(manager, member(), salesRep, mayGive)).toBe(false);
  });
});
