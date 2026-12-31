import { fireEvent, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import type {
  LeadListItemResponse,
  LeadResponse,
  LeadSourceResponse,
  LifecycleStageResponse,
  SessionResponse,
} from "../api/generated/model";
import { abc, mockApi, sessionIn, tom } from "../test/mockApi";
import { renderApp } from "../test/renderApp";
import { closingOutcome, correctionTargets, nextMove } from "./leadStages";

afterEach(() => {
  vi.unstubAllGlobals();
});

const page = <T,>(items: T[]) => ({ items, page: 1, pageSize: 20, total: items.length });

const stage = (
  id: string,
  name: string,
  position: number,
  extra: Partial<LifecycleStageResponse> = {},
): LifecycleStageResponse => ({
  id,
  name,
  kind: "LEAD",
  color: "blue",
  position,
  needsQuote: false,
  version: 0,
  ...extra,
});
const stages = [
  stage("s-new", "New", 1),
  stage("s-contacted", "Contacted", 2),
  stage("s-quoted", "Quoted", 3, { needsQuote: true }),
  stage("s-won", "Won", 4, { outcome: "WON" }),
  stage("s-lost", "Lost", 5, { outcome: "LOST" }),
  stage("s-disq", "Disqualified", 6, { outcome: "DISQUALIFIED" }),
];
const ref = (s: LifecycleStageResponse) => ({
  id: s.id,
  name: s.name,
  color: s.color,
  needsQuote: s.needsQuote,
  ...(s.outcome ? { outcome: s.outcome as "WON" | "LOST" | "DISQUALIFIED" } : {}),
});
const [newStage, contacted, quoted, won, lost, disqualified] = stages as [
  LifecycleStageResponse,
  LifecycleStageResponse,
  LifecycleStageResponse,
  LifecycleStageResponse,
  LifecycleStageResponse,
  LifecycleStageResponse,
];

const email: LeadSourceResponse = {
  id: "src-1",
  name: "Email",
  kind: "MANUAL",
  thirdParty: false,
  assignMode: "MANUAL",
  active: true,
  version: 0,
};

const card = (extra: Partial<LeadListItemResponse>): LeadListItemResponse => ({
  id: "l-1",
  name: "Deck",
  personName: "Aroha Smith",
  stage: ref(newStage),
  source: { id: email.id, name: email.name },
  hasQuote: false,
  privacyNoticeStatus: "NOT_REQUIRED",
  owner: { id: tom.id, name: tom.displayName },
  createdAt: "2026-12-18T22:00:00Z",
  version: 2,
  ...extra,
});

const lead = (extra: Partial<LeadResponse>): LeadResponse => ({
  id: "l-1",
  name: "Deck",
  personName: "Aroha Smith",
  customer: { id: "c-1", name: "Aroha Smith", mayOpen: true },
  stage: ref(newStage),
  hasQuote: false,
  source: { id: email.id, name: email.name, thirdParty: false },
  privacyNoticeStatus: "NOT_REQUIRED",
  owner: { id: tom.id, name: tom.displayName },
  createdAt: "2026-12-18T22:00:00Z",
  updatedAt: "2026-12-18T22:00:00Z",
  version: 2,
  ...extra,
});

function managerSession(): SessionResponse {
  const session = sessionIn(abc, [abc]);
  const tenant = session.currentTenant;
  if (tenant === undefined) throw new Error("no tenant");
  return {
    ...session,
    currentTenant: {
      ...tenant,
      role: {
        ...tenant.role,
        name: "Manager",
        scope: "TEAM",
        permissions: [...tenant.role.permissions, "CORRECT_STAGE"],
      },
    },
  };
}

const common = {
  "GET /api/v1/lifecycle-stages": { body: stages },
  "GET /api/v1/lead-sources": { body: page([email]) },
  "GET /api/v1/enquiry-types": {
    body: page([{ id: "et-1", name: "Installation", active: true, version: 0 }]),
  },
  "GET /api/v1/members": { body: page([{ id: tom.id, name: tom.displayName }]) },
  "GET /api/v1/customers": { body: page([]) },
  "GET /api/v1/quotes": { body: page([]) },
  "GET /api/v1/leads/l-1/stage-history": {
    body: page([
      {
        id: "h-1",
        toStage: { id: newStage.id, name: newStage.name },
        creation: true,
        correction: false,
        changedAt: "2026-12-18T22:00:00Z",
        changedBy: { id: tom.id, name: tom.displayName },
      },
    ]),
  },
};

describe("lead stage rules", () => {
  it("offer the next open stage, a quote first where needed, and corrections", () => {
    expect(nextMove(stages, newStage.id, false)).toEqual({ kind: "move", stage: contacted });
    expect(nextMove(stages, contacted.id, false)).toEqual({ kind: "needsQuote", stage: quoted });
    expect(nextMove(stages, quoted.id, true)).toEqual({ kind: "none" });
    expect(closingOutcome(true)).toBe("LOST");
    expect(closingOutcome(false)).toBe("DISQUALIFIED");
    expect(correctionTargets(stages, newStage.id, false).map((s) => s.name)).toEqual([
      "Contacted",
      "Disqualified",
    ]);
    expect(correctionTargets(stages, won.id, true)).toEqual([]);
  });
});

describe("leads", () => {
  it("open from anywhere on their board card", async () => {
    mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...common,
      "GET /api/v1/leads/board": {
        body: {
          wonSince: "2026-11-19T00:00:00Z",
          cardsPerColumn: 50,
          columns: [
            { stage: ref(newStage), count: 1, totalAmount: 0, items: [card({})] },
            { stage: ref(won), count: 0, totalAmount: 0, items: [] },
          ],
        },
      },
      "GET /api/v1/leads/l-1": { body: lead({}) },
    });
    renderApp("/leads");

    const deck = await screen.findByRole("link", { name: "Deck" });
    const cardElement = deck.closest("[draggable='true']");
    if (cardElement === null) throw new Error("no card");
    fireEvent.click(cardElement);

    expect(await screen.findByRole("heading", { name: "Deck" })).toBeInTheDocument();
  });

  it("show on the board by stage and move to the next stage when dropped there", async () => {
    let sent: unknown;
    mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...common,
      "GET /api/v1/leads/board": {
        body: {
          wonSince: "2026-11-19T00:00:00Z",
          cardsPerColumn: 50,
          columns: [
            { stage: ref(newStage), count: 1, totalAmount: 0, items: [card({})] },
            { stage: ref(contacted), count: 0, totalAmount: 0, items: [] },
            { stage: ref(quoted), count: 0, totalAmount: 0, items: [] },
            { stage: ref(won), count: 0, totalAmount: 0, items: [] },
          ],
        },
      },
      "PUT /api/v1/leads/l-1/stage": (body) => {
        sent = body;
        return { body: lead({ stage: ref(contacted), version: 3 }) };
      },
    });
    renderApp("/leads");

    const deck = await screen.findByRole("link", { name: "Deck" });
    const contactedColumn = screen.getByRole("region", { name: "Contacted" });
    const cardElement = deck.closest("[draggable='true']");
    if (cardElement === null) throw new Error("no card");
    fireEvent.dragStart(cardElement, { dataTransfer: { setData: vi.fn() } });
    fireEvent.dragOver(contactedColumn);
    fireEvent.drop(contactedColumn);

    await waitFor(() => {
      expect(sent).toEqual({ stageId: contacted.id, version: 2 });
    });
    expect(await screen.findByText("Moved to Contacted")).toBeInTheDocument();
  });

  it("are won by dropping them on Won, which opens the win page", async () => {
    let sent: unknown;
    mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...common,
      "GET /api/v1/tenant-settings/profile": { body: { name: abc.name, gstRegistered: true } },
      "GET /api/v1/leads/board": {
        body: {
          wonSince: "2026-11-19T00:00:00Z",
          cardsPerColumn: 50,
          columns: [
            { stage: ref(newStage), count: 1, totalAmount: 0, items: [card({})] },
            { stage: ref(won), count: 0, totalAmount: 0, items: [] },
          ],
        },
      },
      "GET /api/v1/leads/l-1": () => ({
        body:
          sent === undefined
            ? lead({ amount: 4000, hasQuote: true, wantedDate: "2027-02-01" })
            : lead({
                stage: ref(won),
                closedAt: "2026-12-19T01:00:00Z",
                project: { id: "p-1", name: "Deck build" },
                version: 3,
              }),
      }),
      "POST /api/v1/leads/l-1/win": (body) => {
        sent = body;
        return {
          body: lead({
            stage: ref(won),
            closedAt: "2026-12-19T01:00:00Z",
            project: { id: "p-1", name: "Deck build" },
            version: 3,
          }),
        };
      },
    });
    renderApp("/leads");

    const deck = await screen.findByRole("link", { name: "Deck" });
    const wonColumn = screen.getByRole("region", { name: "Won" });
    const cardElement = deck.closest("[draggable='true']");
    if (cardElement === null) throw new Error("no card");
    fireEvent.dragStart(cardElement, { dataTransfer: { setData: vi.fn() } });
    fireEvent.dragOver(wonColumn);
    fireEvent.drop(wonColumn);

    expect(await screen.findByRole("heading", { name: "Win Deck" })).toBeInTheDocument();
    expect(screen.getByText("The lead's quotes are linked to the project")).toBeInTheDocument();
    const name = screen.getByRole("textbox", { name: /Project name/ });
    await userEvent.clear(name);
    await userEvent.type(name, "Deck build");
    await userEvent.click(screen.getByRole("button", { name: "Mark as won" }));

    await waitFor(() => {
      expect(sent).toEqual({
        projectName: "Deck build",
        amount: 4000,
        dueDate: "2027-02-01",
        version: 2,
      });
    });
    expect(await screen.findByText("Project: Deck build")).toBeInTheDocument();
  });

  it("are listed in the table with open and closed ones", async () => {
    mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...common,
      "GET /api/v1/leads": {
        body: page([
          card({ amount: 1500, hasQuote: true }),
          card({ id: "l-2", name: "Fence", stage: ref(disqualified), companyName: "Kauri Ltd" }),
        ]),
      },
    });
    renderApp("/leads?view=table");

    const fence = await screen.findByRole("link", { name: "Fence" });
    const row = fence.closest("tr");
    if (row === null) throw new Error("no row");
    expect(within(row).getByText("Disqualified")).toBeInTheDocument();
    expect(within(row).getByText("Kauri Ltd")).toBeInTheDocument();
    expect(screen.getByText("$1,500.00")).toBeInTheDocument();
  });

  it("are created for a new person, who turns out to be a colleague's customer", async () => {
    let sent: unknown;
    mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...common,
      "GET /api/v1/customers/match": {
        body: { customer: { id: "c-7", name: "Ben Jones", mayOpen: false } },
      },
      "POST /api/v1/leads": (body) => {
        sent = body;
        return { status: 201, body: lead({ name: "Fence" }) };
      },
      "GET /api/v1/leads/l-1": { body: lead({ name: "Fence" }) },
    });
    renderApp("/leads/new");

    const create = await screen.findByRole("button", { name: "Create lead" });
    await userEvent.click(create);
    expect(await screen.findByText("Enter a name for the job")).toBeInTheDocument();
    expect(screen.getByText("Enter the person's name")).toBeInTheDocument();

    await userEvent.type(screen.getByRole("textbox", { name: /^Job name/ }), "Fence");
    await userEvent.click(screen.getByRole("combobox", { name: /^Enquiry type/ }));
    await userEvent.click(await screen.findByRole("option", { name: "Installation" }));
    await userEvent.type(screen.getByRole("textbox", { name: /^Name/ }), "Benjamin");
    await userEvent.type(screen.getByRole("textbox", { name: /^Email/ }), "ben@example.com");
    await userEvent.click(screen.getByRole("combobox", { name: /^Source/ }));
    await userEvent.click(await screen.findByRole("option", { name: "Email" }));
    expect(await screen.findByText("Ben Jones is already a customer")).toBeInTheDocument();
    expect(screen.getByText(/customer of a colleague/)).toBeInTheDocument();
    await userEvent.click(create);

    await waitFor(() => {
      expect(sent).toMatchObject({
        name: "Fence",
        enquiryTypeId: "et-1",
        sourceId: email.id,
        ownerId: tom.id,
        person: { name: "Benjamin", email: "ben@example.com" },
      });
    });
    expect(await screen.findByRole("heading", { name: "Fence" })).toBeInTheDocument();
  });

  it("move to the next stage from the detail page, and wait for a quote where needed", async () => {
    let sent: unknown;
    mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...common,
      "GET /api/v1/leads/l-1": { body: lead({}) },
      "PUT /api/v1/leads/l-1/stage": (body) => {
        sent = body;
        return { body: lead({ stage: ref(contacted), version: 3 }) };
      },
    });
    renderApp("/leads/l-1");

    expect(await screen.findByText("Created at New")).toBeInTheDocument();
    await userEvent.click(await screen.findByRole("button", { name: "Move to Contacted" }));
    await waitFor(() => {
      expect(sent).toEqual({ stageId: contacted.id, version: 2 });
    });
  });

  it("are disqualified with a reason and corrected by roles with the switch", async () => {
    const sent: Record<string, unknown> = {};
    mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...common,
      "GET /api/v1/leads/l-1": { body: lead({ stage: ref(contacted) }) },
      "PUT /api/v1/leads/l-1/stage": (body) => {
        sent.stage = body;
        return { body: lead({ stage: ref(disqualified), version: 3 }) };
      },
      "POST /api/v1/leads/l-1/stage-correction": (body) => {
        sent.correction = body;
        return { body: lead({ stage: ref(newStage), version: 3 }) };
      },
    });
    renderApp("/leads/l-1");

    // Without a quote the next stage waits, and Lost is not offered
    expect(await screen.findByRole("button", { name: "Move to Quoted" })).toHaveAttribute(
      "data-disabled",
    );
    expect(screen.queryByRole("button", { name: "Mark as lost" })).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "More actions" }));
    await userEvent.click(await screen.findByRole("menuitem", { name: "Disqualify" }));
    const dialog = await screen.findByRole("dialog");
    await userEvent.click(within(dialog).getByRole("button", { name: "Disqualify" }));
    expect(await within(dialog).findByText("Enter a reason")).toBeInTheDocument();
    await userEvent.type(within(dialog).getByRole("textbox", { name: /^Reason/ }), "Spam");
    await userEvent.click(within(dialog).getByRole("button", { name: "Disqualify" }));
    await waitFor(() => {
      expect(sent.stage).toEqual({ stageId: disqualified.id, reason: "Spam", version: 2 });
    });

    await userEvent.click(screen.getByRole("button", { name: "More actions" }));
    await userEvent.click(await screen.findByRole("menuitem", { name: "Correct stage" }));
    const correctDialog = await screen.findByRole("dialog");
    await userEvent.click(within(correctDialog).getByRole("combobox", { name: /^Stage/ }));
    const options = await screen.findAllByRole("option");
    expect(options.map((option) => option.textContent)).toEqual(["New", "Disqualified"]);
    await userEvent.click(screen.getByRole("option", { name: "New" }));
    await userEvent.click(within(correctDialog).getByRole("button", { name: "Correct stage" }));
    await waitFor(() => {
      expect(sent.correction).toEqual({ stageId: newStage.id, version: 2 });
    });
    expect(lost.name).toBe("Lost");
  });

  it("are handed over to a colleague, and the member leaves a lead they no longer see", async () => {
    let sent: unknown;
    const mere = { id: "u-2", name: "Mere Ngata" };
    mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...common,
      "GET /api/v1/members": { body: page([{ id: tom.id, name: tom.displayName }, mere]) },
      "GET /api/v1/leads": { body: page([]) },
      "GET /api/v1/leads/board": {
        body: { wonSince: "2026-11-19T00:00:00Z", cardsPerColumn: 50, columns: [] },
      },
      "GET /api/v1/leads/l-1": { body: lead({}) },
      "POST /api/v1/leads/l-1/hand-over": (body) => {
        sent = body;
        return { body: lead({ owner: mere, version: 3 }) };
      },
    });
    renderApp("/leads/l-1");

    // The lead's actions are in the rail, as on a project, with Download styled like the rest
    const rail = await screen.findByRole("complementary", { name: "Lead actions" });
    expect(within(rail).getByRole("button", { name: "Quote" })).toBeInTheDocument();
    const email = within(rail).getByRole("button", { name: "Email" });
    const download = within(rail).getByRole("button", { name: "Download" });
    expect(download.className).toContain(email.className);
    await userEvent.click(within(rail).getByRole("button", { name: "Hand over" }));
    const dialog = await screen.findByRole("dialog");
    await userEvent.click(within(dialog).getByRole("combobox", { name: /^New owner/ }));
    await userEvent.click(await screen.findByRole("option", { name: mere.name }));
    await userEvent.click(within(dialog).getByRole("button", { name: "Hand over" }));
    await waitFor(() => {
      expect(sent).toEqual({ toUserId: mere.id, version: 2 });
    });
    expect(await screen.findByText("Lead handed over to Mere Ngata")).toBeInTheDocument();
    expect(await screen.findByRole("heading", { name: "Leads" })).toBeInTheDocument();
  });

  it("are deleted after confirming, and a third-party person is marked as told", async () => {
    const sent: Record<string, unknown> = {};
    mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...common,
      "GET /api/v1/leads": { body: page([]) },
      "GET /api/v1/leads/board": {
        body: { wonSince: "2026-11-19T00:00:00Z", cardsPerColumn: 50, columns: [] },
      },
      "GET /api/v1/leads/l-1": { body: lead({ privacyNoticeStatus: "PENDING" }) },
      "POST /api/v1/leads/l-1/privacy-notified": (body) => {
        sent.privacy = body;
        return { body: lead({ privacyNoticeStatus: "NOTIFIED", version: 3 }) };
      },
      "DELETE /api/v1/leads/l-1": () => {
        sent.deleted = true;
        return { status: 204 };
      },
    });
    renderApp("/leads/l-1");

    await userEvent.click(await screen.findByRole("button", { name: "Mark as notified" }));
    await waitFor(() => {
      expect(sent.privacy).toEqual({ version: 2 });
    });

    await userEvent.click(screen.getByRole("button", { name: "More actions" }));
    await userEvent.click(await screen.findByRole("menuitem", { name: "Delete" }));
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByText("Delete Deck?")).toBeInTheDocument();
    await userEvent.click(within(dialog).getByRole("button", { name: "Delete" }));
    await waitFor(() => {
      expect(sent.deleted).toBe(true);
    });
    expect(await screen.findByText("Lead deleted")).toBeInTheDocument();
  });

  it("show on their customer's page, with a way to add one", async () => {
    mockApi({
      "GET /api/v1/session": { body: managerSession() },
      ...common,
      "GET /api/v1/customers/c-1": {
        body: {
          id: "c-1",
          name: "Aroha Smith",
          type: "PERSON",
          stage: { id: "cs-1", name: "Customer", color: "green" },
          source: { id: email.id, name: email.name, thirdParty: false },
          privacyNoticeStatus: "NOT_REQUIRED",
          owner: { id: tom.id, name: tom.displayName },
          createdAt: "2026-12-18T22:00:00Z",
          updatedAt: "2026-12-18T22:00:00Z",
          version: 1,
        },
      },
      "GET /api/v1/leads": { body: page([card({ amount: 1200 })]) },
    });
    renderApp("/customers/c-1");

    expect(await screen.findByRole("link", { name: "Deck" })).toHaveAttribute("href", "/leads/l-1");
    expect(screen.getByRole("link", { name: "New lead" })).toHaveAttribute(
      "href",
      "/leads/new?customer=c-1",
    );
  });
});
