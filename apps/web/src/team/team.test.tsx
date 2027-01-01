import { screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { Permission, SessionResponse } from "../api/generated/model";
import { abc, mockApi, sessionIn } from "../test/mockApi";
import { renderApp } from "../test/renderApp";

afterEach(() => {
  vi.unstubAllGlobals();
});

function sessionWith(permissions: Permission[]): SessionResponse {
  const session = sessionIn(abc, [abc]);
  const tenant = session.currentTenant;
  if (tenant === undefined) throw new Error("no tenant");
  return { ...session, currentTenant: { ...tenant, role: { ...tenant.role, permissions } } };
}

const empty = { items: [], page: 1, pageSize: 20, total: 0 };

describe("the Team page", () => {
  it("opens from the menu for managing members, without the business settings", async () => {
    mockApi({
      "GET /api/v1/session": { body: sessionWith(["MANAGE_MEMBERS"]) },
      "GET /api/v1/members/managed?page=1&pageSize=20": { body: empty },
    });
    renderApp("/settings/members");

    // The old address lands on the Team page
    expect(await screen.findByRole("link", { name: "Team" })).toBeInTheDocument();
    expect(await screen.findByRole("link", { name: "Members" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Teams" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Roles and permissions" })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Settings" })).not.toBeInTheDocument();
  });

  it("is missing from the menu for business settings only", async () => {
    mockApi({
      "GET /api/v1/session": { body: sessionWith(["MANAGE_SETTINGS"]) },
    });
    renderApp("/team");

    expect(
      await screen.findByText("Your role does not open the team's members, teams or roles."),
    ).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Settings" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Team" })).not.toBeInTheDocument();
  });
});
