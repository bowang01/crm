import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import type {
  CustomerListItemResponse,
  CustomerResponse,
  LeadSourceResponse,
  SessionResponse,
} from "../api/generated/model";
import { abc, mockApi, problem, searchOf, sessionIn, tom } from "../test/mockApi";
import { renderApp } from "../test/renderApp";

afterEach(() => {
  vi.unstubAllGlobals();
});

const page = <T,>(items: T[]) => ({ items, page: 1, pageSize: 20, total: items.length });

function managerSession(): SessionResponse {
  const session = sessionIn(abc, [abc]);
  const tenant = session.currentTenant;
  if (tenant === undefined) throw new Error("no tenant");
  return {
    ...session,
    currentTenant: { ...tenant, role: { ...tenant.role, name: "Manager", scope: "TEAM" } },
  };
}

const prospect = { id: "st-1", name: "Prospect", color: "blue" };
const email: LeadSourceResponse = {
  id: "src-1",
  name: "Email",
  kind: "MANUAL",
  thirdParty: false,
  active: true,
  version: 0,
};
const referral: LeadSourceResponse = { ...email, id: "src-2", name: "Referral", thirdParty: true };

const listItem = (extra: Partial<CustomerListItemResponse>): CustomerListItemResponse => ({
  id: "c-1",
  name: "Aroha Smith",
  enquiryOnly: false,
  stage: prospect,
  source: { id: email.id, name: email.name, thirdParty: false },
  privacyNoticeStatus: "NOT_REQUIRED",
  owner: { id: tom.id, name: tom.displayName },
  createdAt: "2026-12-18T22:00:00Z",
  ...extra,
});

const detail = (extra: Partial<CustomerResponse>): CustomerResponse => ({
  id: "c-2",
  name: "Ben Jones",
  countryCode: "NZ",
  enquiryOnly: true,
  source: { id: referral.id, name: referral.name, thirdParty: true },
  sourceDetail: "Sam from the club",
  privacyNoticeStatus: "PENDING",
  createdAt: "2026-12-18T22:00:00Z",
  updatedAt: "2026-12-18T22:00:00Z",
  version: 3,
  ...extra,
});

const settingsLists = {
  // The leads block on the customer page
  "GET /api/v1/leads": { body: page([]) },
  "GET /api/v1/lifecycle-stages": {
    body: [{ ...prospect, kind: "CUSTOMER", position: 1, needsQuote: false, version: 0 }],
  },
  "GET /api/v1/lead-sources": { body: page([email, referral]) },
  "GET /api/v1/enquiry-types": { body: page([]) },
  "GET /api/v1/members": {
    body: page([
      { id: tom.id, name: tom.displayName },
      { id: "u-2", name: "Kim Lee" },
    ]),
  },
};

describe("customers", () => {
  it("are listed with their status, and searched on the server", async () => {
    const fetchMock = mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...settingsLists,
      "GET /api/v1/customers": {
        body: page([
          listItem({}),
          listItem({
            id: "c-2",
            name: "Ben Jones",
            enquiryOnly: true,
            stage: undefined,
            owner: undefined,
            privacyNoticeStatus: "PENDING",
          }),
        ]),
      },
    });
    renderApp("/customers");

    expect(await screen.findByRole("link", { name: "Aroha Smith" })).toBeInTheDocument();
    const benRow = screen.getByRole("link", { name: "Ben Jones" }).closest("tr");
    if (benRow === null) throw new Error("no row");
    expect(within(benRow).getByText("Enquiry only")).toBeInTheDocument();
    expect(within(benRow).getByText("Notice needed")).toBeInTheDocument();
    expect(screen.getByRole("columnheader", { name: /Owner/ })).toBeInTheDocument();

    await userEvent.type(screen.getByRole("textbox", { name: /Search name/ }), "021 555");
    await waitFor(() => {
      const searches = fetchMock.mock.calls
        .filter(([input]) => searchOf(input).includes("q="))
        .map(([input]) => new URLSearchParams(searchOf(input)).get("q"));
      expect(searches).toContain("021 555");
    });
  });

  it("are added with the chosen source and the member as owner", async () => {
    let sent: unknown;
    mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...settingsLists,
      "GET /api/v1/customers": { body: page([]) },
      "POST /api/v1/customers": (body) => {
        sent = body;
        return { status: 201, body: detail({ id: "c-9", name: "Mere Tane" }) };
      },
      "GET /api/v1/customers/c-9": { body: detail({ id: "c-9", name: "Mere Tane" }) },
    });
    renderApp("/customers");

    expect(await screen.findByText(/No customers yet/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "New customer" }));
    const dialog = await screen.findByRole("dialog");
    await userEvent.click(within(dialog).getByRole("button", { name: "Save" }));
    expect(await within(dialog).findByText("Enter the person's name")).toBeInTheDocument();
    expect(within(dialog).getByText("Choose where this customer came from")).toBeInTheDocument();

    await userEvent.type(within(dialog).getByRole("textbox", { name: /^Name/ }), " Mere Tane ");
    await userEvent.click(within(dialog).getByRole("combobox", { name: /^Source/ }));
    await userEvent.click(await screen.findByRole("option", { name: "Referral" }));
    expect(within(dialog).getByText(/collected by someone else/)).toBeInTheDocument();
    await userEvent.click(within(dialog).getByRole("button", { name: "Save" }));

    await waitFor(() => {
      expect(sent).toMatchObject({ name: "Mere Tane", sourceId: referral.id, ownerId: tom.id });
    });
    expect(await screen.findByRole("heading", { name: "Mere Tane" })).toBeInTheDocument();
  });

  it("can be given to a colleague found by name, and stay off the list when out of scope", async () => {
    let sent: unknown;
    const repSession = sessionIn(abc, [abc]);
    const fetchMock = mockApi({
      "GET /api/v1/session": { body: repSession },
      ...settingsLists,
      "GET /api/v1/customers": { body: page([]) },
      "POST /api/v1/customers": (body) => {
        sent = body;
        return {
          status: 201,
          body: detail({ id: "c-9", name: "Mere Tane", owner: { id: "u-2", name: "Kim Lee" } }),
        };
      },
    });
    renderApp("/customers");

    await userEvent.click(await screen.findByRole("button", { name: "New customer" }));
    const dialog = await screen.findByRole("dialog");
    await userEvent.type(within(dialog).getByRole("textbox", { name: /^Name/ }), "Mere Tane");
    await userEvent.click(within(dialog).getByRole("combobox", { name: /^Source/ }));
    await userEvent.click(await screen.findByRole("option", { name: "Email" }));
    const owner = within(dialog).getByRole("combobox", { name: /^Owner/ });
    expect(owner).toHaveValue("Tom Baker (me)");
    await userEvent.clear(owner);
    await userEvent.type(owner, "Kim");
    await waitFor(() => {
      const searches = fetchMock.mock.calls
        .map(([input]) => new URLSearchParams(searchOf(input)))
        .filter((params) => params.get("q") === "Kim");
      expect(searches.some((params) => params.get("reach") === "CREATE")).toBe(true);
    });
    await userEvent.click(await screen.findByRole("option", { name: "Kim Lee" }));
    await userEvent.click(within(dialog).getByRole("button", { name: "Save" }));

    await waitFor(() => {
      expect(sent).toMatchObject({ name: "Mere Tane", ownerId: "u-2" });
    });
    expect(await screen.findByText(/Customer added for Kim Lee/)).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Customers" })).toBeInTheDocument();
  });

  it("show a clash of emails on the email field", async () => {
    mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...settingsLists,
      "GET /api/v1/customers/c-2": { body: detail({}) },
      "PUT /api/v1/customers/c-2": problem(409, "DUPLICATE_EMAIL"),
    });
    renderApp("/customers/c-2");

    await userEvent.click(await screen.findByRole("button", { name: "Edit" }));
    const dialog = await screen.findByRole("dialog");
    await userEvent.type(
      within(dialog).getByRole("textbox", { name: /^Email/ }),
      "kim@example.com",
    );
    await userEvent.click(within(dialog).getByRole("button", { name: "Save" }));

    expect(
      await within(dialog).findByText("Another customer already uses this email."),
    ).toBeInTheDocument();
  });

  it("need a privacy notice when a third party gave their details", async () => {
    let sent: unknown;
    mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...settingsLists,
      "GET /api/v1/customers/c-2": { body: detail({}) },
      "POST /api/v1/customers/c-2/privacy-notified": (body) => {
        sent = body;
        return { body: detail({ privacyNoticeStatus: "NOTIFIED", version: 4 }) };
      },
    });
    renderApp("/customers/c-2");

    expect(await screen.findByRole("heading", { name: "Ben Jones" })).toBeInTheDocument();
    expect(screen.getByText(/require us to tell Ben Jones/)).toBeInTheDocument();
    expect(screen.getByText("Referral, Sam from the club")).toBeInTheDocument();
    expect(screen.getByText("19/12/2026")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Mark as notified" }));

    await waitFor(() => {
      expect(sent).toEqual({ version: 3 });
    });
  });

  it("change status by hand when they have an owner", async () => {
    let sent: unknown;
    const owned = detail({
      enquiryOnly: false,
      stage: prospect,
      owner: { id: tom.id, name: tom.displayName },
      privacyNoticeStatus: "NOT_REQUIRED",
    });
    mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...settingsLists,
      "GET /api/v1/lifecycle-stages": {
        body: [
          { ...prospect, kind: "CUSTOMER", position: 1, needsQuote: false, version: 0 },
          {
            id: "st-2",
            name: "Active",
            color: "green",
            kind: "CUSTOMER",
            position: 2,
            needsQuote: false,
            version: 0,
          },
        ],
      },
      "GET /api/v1/customers/c-2": { body: owned },
      "PUT /api/v1/customers/c-2/stage": (body) => {
        sent = body;
        return { body: { ...owned, stage: { id: "st-2", name: "Active", color: "green" } } };
      },
    });
    renderApp("/customers/c-2");

    await userEvent.click(await screen.findByRole("combobox", { name: "Status" }));
    await userEvent.click(await screen.findByRole("option", { name: "Active" }));

    await waitFor(() => {
      expect(sent).toEqual({ stageId: "st-2", version: 3 });
    });
  });

  it("are handed over to a member within reach, and leave the page when out of scope", async () => {
    let sent: unknown;
    const owned = detail({
      enquiryOnly: false,
      stage: prospect,
      owner: { id: tom.id, name: tom.displayName },
      privacyNoticeStatus: "NOT_REQUIRED",
    });
    const fetchMock = mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...settingsLists,
      "GET /api/v1/customers": { body: page([]) },
      "GET /api/v1/customers/c-2": { body: owned },
      "POST /api/v1/customers/c-2/hand-over": (body) => {
        sent = body;
        return {
          body: { ...owned, owner: { id: "u-2", name: "Kim Lee" }, version: 4 },
        };
      },
    });
    renderApp("/customers/c-2");

    await userEvent.click(await screen.findByRole("button", { name: "Hand over" }));
    await userEvent.click(await screen.findByRole("combobox", { name: "Hand over to" }));
    await userEvent.click(await screen.findByRole("option", { name: "Kim Lee" }));
    await userEvent.click(
      within(screen.getByRole("dialog")).getByRole("button", { name: "Hand over" }),
    );

    await waitFor(() => {
      expect(sent).toEqual({ toUserId: "u-2", moveOpenLeads: true, version: 3 });
    });
    expect(await screen.findByText("Customer handed over to Kim Lee")).toBeInTheDocument();
    expect(
      fetchMock.mock.calls.some(([input]) => searchOf(input).includes("reach=HAND_OVER")),
    ).toBe(true);
    // Kim is in no team of the manager, so the customer is out of reach: back to the list
    expect(await screen.findByRole("heading", { name: "Customers" })).toBeInTheDocument();
  });

  it("cannot be deleted while they have open work", async () => {
    let deleted = false;
    mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...settingsLists,
      "GET /api/v1/customers/c-2": { body: detail({}) },
      "DELETE /api/v1/customers/c-2": () => {
        deleted = true;
        return problem(409, "CUSTOMER_HAS_OPEN_WORK");
      },
    });
    renderApp("/customers/c-2");

    await userEvent.click(await screen.findByRole("button", { name: "More actions" }));
    await userEvent.click(await screen.findByRole("menuitem", { name: "Delete" }));
    expect(await screen.findByText("Delete Ben Jones?")).toBeInTheDocument();
    await userEvent.click(
      within(screen.getByRole("dialog")).getByRole("button", { name: "Delete" }),
    );

    expect(
      await screen.findByText("This customer still has open leads or unfinished projects."),
    ).toBeInTheDocument();
    expect(deleted).toBe(true);
    expect(screen.getByRole("heading", { name: "Ben Jones" })).toBeInTheDocument();
  });

  it("offer neither hand-over nor delete to a role without them", async () => {
    const session = managerSession();
    const tenant = session.currentTenant;
    if (tenant === undefined) throw new Error("no tenant");
    mockApi({
      "GET /api/v1/session": {
        body: {
          ...session,
          currentTenant: {
            ...tenant,
            role: { ...tenant.role, handOverScope: "NONE", canDelete: false },
          },
        },
      },
      ...settingsLists,
      "GET /api/v1/customers/c-2": { body: detail({}) },
    });
    renderApp("/customers/c-2");

    expect(await screen.findByRole("heading", { name: "Ben Jones" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Hand over" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "More actions" })).not.toBeInTheDocument();
  });

  it("are found from any page with Ctrl K, together with leads", async () => {
    mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...settingsLists,
      "GET /api/v1/customers": { body: page([listItem({ companyName: "Smith Builders" })]) },
      "GET /api/v1/leads": {
        body: page([
          {
            id: "l-1",
            name: "Deck for Aroha",
            personName: "Aroha Smith",
            stage: { id: "s-new", name: "New", color: "blue", needsQuote: false },
            source: { id: "src-1", name: "Email" },
            hasQuote: false,
            privacyNoticeStatus: "NOT_REQUIRED",
            createdAt: "2026-12-18T22:00:00Z",
            version: 1,
          },
        ]),
      },
      "GET /api/v1/customers/c-1": {
        body: detail({ id: "c-1", name: "Aroha Smith", privacyNoticeStatus: "NOT_REQUIRED" }),
      },
    });
    renderApp("/");

    await userEvent.click(await screen.findByRole("button", { name: /Search/ }));
    await userEvent.type(
      await screen.findByRole("textbox", { name: /Search customers and leads/ }),
      "aro",
    );
    expect(await screen.findByText("Deck for Aroha")).toBeInTheDocument();
    await userEvent.click(await screen.findByText("Smith Builders"));

    expect(await screen.findByRole("heading", { name: "Aroha Smith" })).toBeInTheDocument();
  });

  it("show not found for a customer outside the scope", async () => {
    mockApi({
      "GET /api/v1/session": { body: managerSession() },
      "GET /api/v1/customers/c-404": problem(404, "NOT_FOUND"),
    });
    renderApp("/customers/c-404");

    expect(
      await screen.findByText("This record does not exist or you cannot open it."),
    ).toBeInTheDocument();
  });
});
