import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { LeadSourceResponse, PoolEnquiryResponse } from "../api/generated/model";
import { abc, bodyOf, mockApi, pathOf, problem, sessionIn } from "../test/mockApi";
import { renderApp } from "../test/renderApp";

afterEach(() => {
  vi.unstubAllGlobals();
});

const page = <T,>(items: T[]) => ({ items, page: 1, pageSize: 20, total: items.length });

const enquiry = (extra: Partial<PoolEnquiryResponse> = {}): PoolEnquiryResponse => ({
  id: "p-1",
  source: { id: "so-web", name: "Our website" },
  sourceDetail: "/contact",
  consentEmail: false,
  consentSms: false,
  enquiryType: { id: "et-repair", name: "Repair" },
  name: "Aroha Smith",
  companyName: "Kauri Ltd",
  phone: "021 555 1234",
  email: "aroha@example.co.nz",
  message: "Need the deck repaired",
  privacyNoticeStatus: "NOT_REQUIRED",
  status: "OPEN",
  receivedAt: "2026-12-19T22:00:00Z",
  version: 0,
  ...extra,
});

const sources = {
  items: [
    {
      id: "so-web",
      name: "Our website",
      kind: "WEBSITE",
      thirdParty: false,
      active: true,
      version: 0,
    },
    {
      id: "so-phone",
      name: "Phone enquiry",
      kind: "MANUAL",
      thirdParty: false,
      active: true,
      version: 0,
    },
  ],
  page: 1,
  pageSize: 100,
  total: 2,
};

const common = {
  "GET /api/v1/session": { body: sessionIn(abc, [abc]) },
  "GET /api/v1/notifications/unread-count": { body: { count: 0 } },
  "GET /api/v1/lead-sources?pageSize=100": { body: sources },
  "GET /api/v1/enquiry-types?pageSize=100": {
    body: {
      items: [{ id: "et-repair", name: "Repair", active: true, version: 0 }],
      page: 1,
      pageSize: 100,
      total: 1,
    },
  },
};

describe("pool page", () => {
  it("lists the open enquiries with their source and the privacy notice", async () => {
    mockApi({
      ...common,
      "GET /api/v1/pool?page=1&pageSize=20": {
        body: page([
          enquiry(),
          enquiry({
            id: "p-2",
            name: "Mere Ngata",
            privacyNoticeStatus: "PENDING",
            message: undefined,
          }),
        ]),
      },
    });
    renderApp("/pool");

    expect(await screen.findByText("Aroha Smith")).toBeInTheDocument();
    expect(screen.getByText("Need the deck repaired")).toBeInTheDocument();
    expect(screen.getAllByText("Our website, /contact")).toHaveLength(2);
    expect(screen.getByText("Notice needed")).toBeInTheDocument();
    // Only website and platform sources can be filtered on
    expect(screen.getByRole("combobox", { name: "Source" })).toBeInTheDocument();
  });

  it("says when the pool is empty", async () => {
    mockApi({ ...common, "GET /api/v1/pool?page=1&pageSize=20": { body: page([]) } });
    renderApp("/pool");

    expect(await screen.findByText("The pool is empty")).toBeInTheDocument();
  });

  it("claims any enquiry in one click, also one without an enquiry type", async () => {
    let claimed = false;
    mockApi({
      ...common,
      "GET /api/v1/pool?page=1&pageSize=20": { body: page([enquiry({ enquiryType: undefined })]) },
      "POST /api/v1/leads/from-pool/p-1": () => {
        claimed = true;
        return { status: 409, body: { code: "CONFLICT", message: "taken" } };
      },
    });
    renderApp("/pool");

    expect(await screen.findByRole("button", { name: "Convert to lead" })).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Claim" }));

    await waitFor(() => {
      expect(claimed).toBe(true);
    });
  });

  it("opens the new lead page filled from the enquiry", async () => {
    mockApi({
      ...common,
      "GET /api/v1/pool?page=1&pageSize=20": { body: page([enquiry()]) },
      "GET /api/v1/pool/p-1": { body: enquiry() },
    });
    renderApp("/pool");

    await userEvent.click(await screen.findByRole("button", { name: "Convert to lead" }));

    expect(await screen.findByRole("heading", { name: "New lead" })).toBeInTheDocument();
    // The form is filled from the enquiry, and the source cannot change
    expect(await screen.findByDisplayValue("Aroha Smith")).toBeInTheDocument();
    expect(screen.getByDisplayValue("aroha@example.co.nz")).toBeInTheDocument();
    expect(screen.getByDisplayValue("Need the deck repaired")).toBeInTheDocument();
    expect(screen.getByText("From the pool")).toBeInTheDocument();
    expect(screen.getByRole("combobox", { name: /^Source\s*\*?$/ })).toBeDisabled();
  });

  it("discards an enquiry after a confirmation", async () => {
    const fetchMock = mockApi({
      ...common,
      "GET /api/v1/pool?page=1&pageSize=20": { body: page([enquiry()]) },
      "POST /api/v1/pool/p-1/discard": { status: 204 },
    });
    renderApp("/pool");

    await userEvent.click(await screen.findByRole("button", { name: "Discard" }));
    const dialog = await screen.findByRole("dialog");
    await userEvent.click(within(dialog).getByRole("button", { name: "Discard" }));

    await waitFor(() => {
      const sent = fetchMock.mock.calls.find(
        ([input, init]) => pathOf(input) === "/api/v1/pool/p-1/discard" && init?.method === "POST",
      );
      expect(bodyOf(sent?.[1])).toEqual({ version: 0 });
    });
    expect(await screen.findByText("Enquiry discarded")).toBeInTheDocument();
  });

  it("tells the member when a colleague took the enquiry first", async () => {
    mockApi({
      ...common,
      "GET /api/v1/pool?page=1&pageSize=20": { body: page([enquiry()]) },
      "POST /api/v1/pool/p-1/discard": problem(409, "CONFLICT"),
    });
    renderApp("/pool");

    await userEvent.click(await screen.findByRole("button", { name: "Discard" }));
    await userEvent.click(
      within(await screen.findByRole("dialog")).getByRole("button", { name: "Discard" }),
    );

    expect(
      await screen.findByText("This change is not possible in the record's current state."),
    ).toBeInTheDocument();
  });

  it("shows an error with a retry when the list cannot be read", async () => {
    mockApi({ ...common, "GET /api/v1/pool?page=1&pageSize=20": problem(409, "CONFLICT") });
    renderApp("/pool");

    expect(
      await screen.findByText("This change is not possible in the record's current state."),
    ).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Try again" })).toBeInTheDocument();
  });

  it("is closed to roles without the switch and hidden in the menu", async () => {
    const session = sessionIn(abc, [abc]);
    if (session.currentTenant) {
      session.currentTenant.role.permissions = session.currentTenant.role.permissions.filter(
        (permission) => permission !== "USE_POOL",
      );
    }
    mockApi({ ...common, "GET /api/v1/session": { body: session } });
    renderApp("/pool");

    expect(await screen.findByRole("heading", { name: "No access" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Pool" })).not.toBeInTheDocument();
  });
});

describe("pool on the home page and in the menu", () => {
  it("shows how many enquiries wait", async () => {
    mockApi({
      ...common,
      "GET /api/v1/pool/summary": { body: { openCount: 4 } },
      "GET /api/v1/leads/summary": { status: 404 },
    });
    renderApp("/");

    expect(await screen.findByText("Waiting in the pool")).toBeInTheDocument();
    expect(await screen.findByText("Open the pool")).toBeInTheDocument();
    expect(screen.getAllByText("4").length).toBeGreaterThan(0);
    expect(screen.getByRole("link", { name: "Pool" })).toHaveAttribute("href", "/pool");
  });
});

describe("source settings", () => {
  const admin = () => {
    const session = sessionIn(abc, [abc]);
    if (session.currentTenant) {
      session.currentTenant.role.permissions = [
        ...session.currentTenant.role.permissions,
        "MANAGE_SETTINGS",
      ];
    }
    return session;
  };
  const website: LeadSourceResponse = {
    id: "so-web",
    name: "Our website",
    kind: "WEBSITE",
    thirdParty: false,
    assignMode: "MANUAL",
    active: true,
    inUse: false,
    recordCount: 0,
    intakeKey: "abc123KEY",
    version: 0,
  };

  it("shows the intake address and form code of a website source and replaces the key", async () => {
    const fetchMock = mockApi({
      "GET /api/v1/session": { body: admin() },
      "GET /api/v1/notifications/unread-count": { body: { count: 0 } },
      "GET /api/v1/lead-sources?page=1&pageSize=100": {
        body: { items: [website], page: 1, pageSize: 100, total: 1 },
      },
      "POST /api/v1/lead-sources/so-web/intake-key": {
        body: { ...website, intakeKey: "newKEY456", version: 1 },
      },
    });
    renderApp("/settings/sources");

    await userEvent.click(await screen.findByRole("button", { name: "How to connect" }));
    const dialog = await screen.findByRole("dialog", { name: "Connect Our website" });
    // A website source offers instructions to send; the code sits in the developer options
    expect(
      within(dialog).getByRole("button", { name: "Copy instructions for your web developer" }),
    ).toBeInTheDocument();
    await userEvent.click(within(dialog).getByRole("button", { name: "Developer options" }));
    expect(
      within(dialog).getAllByText(/\/api\/v1\/public\/enquiries\/abc123KEY/, { selector: "pre" }),
    ).toHaveLength(4);
    // The plain form and the script version both carry the honeypot; a website source has no Google block
    expect(within(dialog).getAllByText(/name="website"/)).toHaveLength(2);
    expect(within(dialog).queryByText("Google Ads lead form")).not.toBeInTheDocument();

    await userEvent.click(within(dialog).getByRole("button", { name: "Replace the address" }));
    const confirm = await screen.findByRole("dialog", { name: "Replace the address?" });
    await userEvent.click(within(confirm).getByRole("button", { name: "Replace the address" }));

    expect(await screen.findByText("The address was replaced")).toBeInTheDocument();
    expect(
      await within(dialog).findAllByText(/enquiries\/newKEY456/, { selector: "pre" }),
    ).toHaveLength(4);
    const sent = fetchMock.mock.calls.find(
      ([input]) => pathOf(input) === "/api/v1/lead-sources/so-web/intake-key",
    );
    expect(bodyOf(sent?.[1])).toEqual({ version: 0 });
  });

  it("adds a platform source, which always needs the privacy notice", async () => {
    const fetchMock = mockApi({
      "GET /api/v1/session": { body: admin() },
      "GET /api/v1/notifications/unread-count": { body: { count: 0 } },
      "GET /api/v1/lead-sources?page=1&pageSize=100": {
        body: { items: [], page: 1, pageSize: 100, total: 0 },
      },
      "POST /api/v1/lead-sources": {
        status: 201,
        body: { ...website, id: "so-new", kind: "PLATFORM" },
      },
    });
    renderApp("/settings/sources");

    await userEvent.click(await screen.findByRole("button", { name: "Add source" }));
    const dialog = await screen.findByRole("dialog");
    await userEvent.type(within(dialog).getByRole("textbox", { name: /Name/ }), "Builderscrack");
    await userEvent.click(within(dialog).getByText("Third-party platform"));
    expect(within(dialog).getByRole("switch", { name: /Collected by someone else/ })).toBeChecked();
    expect(
      within(dialog).getByRole("switch", { name: /Collected by someone else/ }),
    ).toBeDisabled();
    await userEvent.click(within(dialog).getByRole("button", { name: "Save" }));

    await waitFor(() => {
      const sent = fetchMock.mock.calls.find(
        ([input, init]) => pathOf(input) === "/api/v1/lead-sources" && init?.method === "POST",
      );
      expect(bodyOf(sent?.[1])).toEqual({
        name: "Builderscrack",
        kind: "PLATFORM",
        thirdParty: true,
      });
    });
  });
});
