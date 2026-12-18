import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { LifecycleStageResponse, SessionResponse } from "../api/generated/model";
import { abc, bodyOf, mockApi, pathOf, problem, sessionIn } from "../test/mockApi";
import { renderApp } from "../test/renderApp";

afterEach(() => {
  vi.unstubAllGlobals();
});

function adminSession(): SessionResponse {
  const session = sessionIn(abc, [abc]);
  const tenant = session.currentTenant;
  if (tenant === undefined) throw new Error("no tenant");
  return {
    ...session,
    currentTenant: {
      ...tenant,
      role: { ...tenant.role, name: "Admin", admin: true, scope: "ALL", canManageSettings: true },
    },
  };
}

function stage(
  id: string,
  name: string,
  position: number,
  extra: Partial<LifecycleStageResponse> = {},
): LifecycleStageResponse {
  return {
    id,
    kind: "LEAD",
    name,
    color: "gray",
    position,
    needsQuote: false,
    inUse: false,
    recordCount: 0,
    version: 0,
    ...extra,
  };
}

const leadStages = [
  stage("s-new", "New", 1, { inUse: true, recordCount: 2 }),
  stage("s-contacted", "Contacted", 2),
  stage("s-won", "Won", 3, { outcome: "WON" }),
];

/** The element at the index; fails the test when it is missing. */
function at<T>(list: T[], index: number): T {
  const item = list[index];
  if (item === undefined) throw new Error(`No element at ${String(index)}`);
  return item;
}

const page = <T,>(items: T[]) => ({ items, page: 1, pageSize: 100, total: items.length });

describe("business settings", () => {
  it("are hidden from a role without the settings switch", async () => {
    mockApi({ "GET /api/v1/session": { body: sessionIn(abc, [abc]) } });
    renderApp("/settings");

    expect(
      await screen.findByText(
        "Only people whose role may change the business settings can open them.",
      ),
    ).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Settings" })).not.toBeInTheDocument();
  });

  it("save the whole lead lifecycle at once, fixed stages last", async () => {
    let saved: unknown;
    mockApi({
      "GET /api/v1/session": { body: adminSession() },
      "GET /api/v1/lifecycle-stages?kind=LEAD": { body: leadStages },
      "PUT /api/v1/lifecycle-stages?kind=LEAD": (body) => {
        saved = body;
        return { body: leadStages };
      },
    });
    renderApp("/settings/leads");

    const names = await screen.findAllByRole("textbox", { name: "Status name" });
    expect(names).toHaveLength(2);
    // New is in use, so it cannot be deleted
    expect(screen.getAllByRole("button", { name: "Delete" })[0]).toBeDisabled();
    await userEvent.clear(at(names, 1));
    await userEvent.type(at(names, 1), "Site visit");
    await userEvent.click(at(screen.getAllByRole("button", { name: "Move up" }), 1));
    await userEvent.click(screen.getByRole("button", { name: "Save" }));

    expect(await screen.findByText("Lifecycle saved")).toBeInTheDocument();
    expect(saved).toEqual({
      stages: [
        { id: "s-contacted", name: "Site visit", color: "gray", needsQuote: false, version: 0 },
        { id: "s-new", name: "New", color: "gray", needsQuote: false, version: 0 },
        { id: "s-won", name: "Won", color: "gray", needsQuote: false, version: 0 },
      ],
      deleted: [],
    });
  });

  it("send a removed lead stage as deleted", async () => {
    let saved: unknown;
    mockApi({
      "GET /api/v1/session": { body: adminSession() },
      "GET /api/v1/lifecycle-stages?kind=LEAD": { body: leadStages },
      "PUT /api/v1/lifecycle-stages?kind=LEAD": (body) => {
        saved = body;
        return { body: leadStages };
      },
    });
    renderApp("/settings/leads");

    await screen.findAllByRole("textbox", { name: "Status name" });
    await userEvent.click(at(screen.getAllByRole("button", { name: "Delete" }), 1));
    await userEvent.click(screen.getByRole("button", { name: "Save" }));

    expect(await screen.findByText("Lifecycle saved")).toBeInTheDocument();
    expect(saved).toMatchObject({ deleted: [{ id: "s-contacted", version: 0 }] });
    expect((saved as { stages: unknown[] }).stages).toHaveLength(2);
  });

  it("do not save stages with the same name", async () => {
    mockApi({
      "GET /api/v1/session": { body: adminSession() },
      "GET /api/v1/lifecycle-stages?kind=LEAD": { body: leadStages },
    });
    renderApp("/settings/leads");

    const names = await screen.findAllByRole("textbox", { name: "Status name" });
    await userEvent.clear(at(names, 1));
    await userEvent.type(at(names, 1), "won");

    expect(screen.getByRole("button", { name: "Save" })).toBeDisabled();
    expect(screen.getByText("Every status needs its own name.")).toBeInTheDocument();
  });

  it("save the customer choices before the statuses", async () => {
    const customerStages = [
      stage("c-prospect", "Prospect", 1, { kind: "CUSTOMER" }),
      stage("c-active", "Active", 2, { kind: "CUSTOMER" }),
    ];
    const fetchMock = mockApi({
      "GET /api/v1/session": { body: adminSession() },
      "GET /api/v1/lifecycle-stages?kind=CUSTOMER": { body: customerStages },
      "PUT /api/v1/lifecycle-stages?kind=CUSTOMER": { body: customerStages },
      "GET /api/v1/tenant-settings/customer-lifecycle": {
        body: {
          newCustomerStageId: "c-prospect",
          wonCustomerStageId: "c-active",
          showReturnedLabel: true,
          showResurrectedLabel: true,
          version: 3,
        },
      },
      "PUT /api/v1/tenant-settings/customer-lifecycle": (body) => ({ body }),
    });
    renderApp("/settings/customers");

    await userEvent.click(await screen.findByRole("switch", { name: /Resurrected/ }));
    await userEvent.click(screen.getByRole("button", { name: "Save" }));

    expect(await screen.findByText("Lifecycle saved")).toBeInTheDocument();
    const puts = fetchMock.mock.calls.filter(([, init]) => init?.method === "PUT");
    expect(puts.map(([url]) => pathOf(url))).toEqual([
      "/api/v1/tenant-settings/customer-lifecycle",
      "/api/v1/lifecycle-stages",
    ]);
    expect(bodyOf(puts[0]?.[1])).toMatchObject({ showResurrectedLabel: false, version: 3 });
  });

  it("list the lead sources and show a taken name next to the field", async () => {
    mockApi({
      "GET /api/v1/session": { body: adminSession() },
      "GET /api/v1/lead-sources": {
        body: page([
          {
            id: "src-1",
            name: "Referral",
            kind: "MANUAL",
            thirdParty: true,
            active: true,
            inUse: true,
            recordCount: 3,
            version: 0,
          },
        ]),
      },
      "POST /api/v1/lead-sources": problem(409, "NAME_TAKEN"),
    });
    renderApp("/settings/sources");

    const row = (await screen.findByText("Referral")).closest("tr");
    if (row === null) throw new Error("No row for Referral");
    expect(within(row).getByText("Notice needed")).toBeInTheDocument();
    expect(within(row).getByText("3 records")).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Add source" }));
    const dialog = await screen.findByRole("dialog");
    await userEvent.type(within(dialog).getByRole("textbox", { name: /Name/ }), "referral");
    await userEvent.click(within(dialog).getByRole("button", { name: "Save" }));

    await waitFor(() => {
      expect(within(dialog).getByText("This name is already used")).toBeInTheDocument();
    });
  });

  it("delete an unused enquiry type only after confirming", async () => {
    const fetchMock = mockApi({
      "GET /api/v1/session": { body: adminSession() },
      "GET /api/v1/enquiry-types": {
        body: page([
          { id: "et-2", name: "Training", active: true, inUse: false, recordCount: 0, version: 0 },
        ]),
      },
      "DELETE /api/v1/enquiry-types/et-2": { status: 204 },
    });
    renderApp("/settings/enquiry-types");

    await userEvent.click(await screen.findByRole("button", { name: "Actions for Training" }));
    await userEvent.click(await screen.findByRole("menuitem", { name: "Delete" }));
    const dialog = await screen.findByRole("dialog", { name: "Delete Training?" });
    expect(fetchMock.mock.calls.some(([, init]) => init?.method === "DELETE")).toBe(false);
    await userEvent.click(within(dialog).getByRole("button", { name: "Delete" }));

    await waitFor(() => {
      expect(fetchMock.mock.calls.some(([, init]) => init?.method === "DELETE")).toBe(true);
    });
  });

  it("hide an enquiry type in use instead of deleting it", async () => {
    let sent: unknown;
    mockApi({
      "GET /api/v1/session": { body: adminSession() },
      "GET /api/v1/enquiry-types": {
        body: page([
          { id: "et-1", name: "Repair", active: true, inUse: true, recordCount: 1, version: 2 },
        ]),
      },
      "PUT /api/v1/enquiry-types/et-1": (body) => {
        sent = body;
        return { body: { id: "et-1", name: "Repair", active: false, inUse: true, version: 3 } };
      },
    });
    renderApp("/settings/enquiry-types");

    await userEvent.click(await screen.findByRole("button", { name: "Actions for Repair" }));
    expect(await screen.findByRole("menuitem", { name: "Delete" })).toBeDisabled();
    await userEvent.click(screen.getByRole("menuitem", { name: "Hide from lists to choose" }));

    await waitFor(() => {
      expect(sent).toEqual({ name: "Repair", active: false, version: 2 });
    });
  });
});
