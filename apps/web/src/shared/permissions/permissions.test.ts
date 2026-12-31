import { describe, expect, it } from "vitest";
import type { Role } from "../../api/generated/model";
import { mayDo, mayHandOverAny, roleWithin } from "./permissions";

const salesRep: Role = {
  id: "r-1",
  name: "Sales rep",
  admin: false,
  scope: "OWN",
  createScope: "OWN",
  handOverScope: "NONE",
  permissions: ["USE_POOL"],
};
const admin: Role = { ...salesRep, id: "r-0", name: "Admin", admin: true, permissions: [] };

describe("mayDo", () => {
  it("opens a feature block only with its permission", () => {
    expect(mayDo(salesRep, "USE_POOL")).toBe(true);
    expect(mayDo(salesRep, "USE_CAMPAIGNS")).toBe(false);
  });

  it("opens everything for an admin, whose permission list is empty", () => {
    expect(mayDo(admin, "MANAGE_MEMBERS")).toBe(true);
  });

  it("opens nothing before the session has loaded", () => {
    expect(mayDo(undefined, "USE_POOL")).toBe(false);
  });
});

describe("roleWithin", () => {
  const manager: Role = {
    ...salesRep,
    name: "Manager",
    scope: "TEAM",
    createScope: "TEAM",
    handOverScope: "TEAM",
    permissions: ["USE_POOL", "MANAGE_MEMBERS"],
  };
  const reach = { ...manager };

  it("lets a role be given when it has nothing beyond the giver's own", () => {
    expect(roleWithin(manager, reach)).toBe(true);
    expect(roleWithin(manager, { ...reach, scope: "OWN", permissions: ["USE_POOL"] })).toBe(true);
  });

  it("refuses one more permission, one wider scope, or Admin", () => {
    expect(roleWithin(manager, { ...reach, permissions: ["USE_POOL", "MANAGE_SETTINGS"] })).toBe(
      false,
    );
    expect(roleWithin(manager, { ...reach, scope: "ALL" })).toBe(false);
    expect(roleWithin(manager, { ...reach, handOverScope: "ALL" })).toBe(false);
    expect(roleWithin(manager, { ...reach, admin: true })).toBe(false);
  });

  it("lets an admin give any role", () => {
    expect(roleWithin(admin, { ...reach, admin: true, scope: "ALL" })).toBe(true);
  });
});

describe("mayHandOverAny", () => {
  it("needs a hand-over scope other than nobody, or Admin", () => {
    expect(mayHandOverAny(salesRep)).toBe(false);
    expect(mayHandOverAny({ ...salesRep, handOverScope: "TEAM" })).toBe(true);
    expect(mayHandOverAny(admin)).toBe(true);
  });
});
