import { fireEvent, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import type {
  LifecycleStageResponse,
  ProjectListItemResponse,
  ProjectResponse,
  ProjectStageResponse,
} from "../api/generated/model";
import { abc, mockApi, sessionIn, tom } from "../test/mockApi";
import { renderApp } from "../test/renderApp";

afterEach(() => {
  vi.unstubAllGlobals();
});

const page = <T,>(items: T[]) => ({ items, page: 1, pageSize: 20, total: items.length });

const planned: ProjectStageResponse = {
  id: "ps-planned",
  name: "Planned",
  color: "blue",
  completed: false,
};
const inProgress: ProjectStageResponse = {
  id: "ps-progress",
  name: "In progress",
  color: "orange",
  completed: false,
};
const completed: ProjectStageResponse = {
  id: "ps-done",
  name: "Completed",
  color: "teal",
  completed: true,
};
const stageRows: LifecycleStageResponse[] = [planned, inProgress, completed].map(
  (stage, index) => ({
    id: stage.id,
    name: stage.name,
    kind: "PROJECT",
    color: stage.color,
    position: index + 1,
    needsQuote: false,
    ...(stage.completed ? { outcome: "COMPLETED" as const } : {}),
    version: 0,
  }),
);

const card = (extra: Partial<ProjectListItemResponse> = {}): ProjectListItemResponse => ({
  id: "p-1",
  name: "Deck build",
  customer: { id: "c-1", name: "Aroha Smith" },
  stage: planned,
  amount: 4800,
  dueDate: "2027-03-01",
  owner: { id: tom.id, name: tom.displayName },
  createdAt: "2026-12-18T22:00:00Z",
  version: 2,
  ...extra,
});

const project = (extra: Partial<ProjectResponse> = {}): ProjectResponse => ({
  id: "p-1",
  name: "Deck build",
  customer: { id: "c-1", name: "Aroha Smith", mayOpen: true },
  leadId: "l-1",
  stage: planned,
  description: "Kauri deck",
  siteAddress: "1 Queen St",
  amount: 4800,
  owner: { id: tom.id, name: tom.displayName },
  createdAt: "2026-12-18T22:00:00Z",
  updatedAt: "2026-12-18T22:00:00Z",
  version: 2,
  ...extra,
});

const common = {
  "GET /api/v1/session": { body: sessionIn(abc, [abc]) },
  "GET /api/v1/lifecycle-stages": { body: stageRows },
  "GET /api/v1/enquiry-types": { body: page([]) },
  "GET /api/v1/members": { body: page([{ id: tom.id, name: tom.displayName }]) },
  "GET /api/v1/customers": { body: page([]) },
};

describe("projects", () => {
  it("show on the board by status and move to any status when dropped there", async () => {
    let sent: unknown;
    mockApi({
      ...common,
      "GET /api/v1/projects/board": {
        body: {
          completedSince: "2026-11-19T00:00:00Z",
          cardsPerColumn: 50,
          columns: [
            { stage: planned, count: 1, totalAmount: 4800, items: [card()] },
            { stage: inProgress, count: 0, totalAmount: 0, items: [] },
            { stage: completed, count: 0, totalAmount: 0, items: [] },
          ],
        },
      },
      "PUT /api/v1/projects/p-1/stage": (body) => {
        sent = body;
        return { body: project({ stage: completed, version: 3 }) };
      },
    });
    renderApp("/projects");

    const deck = await screen.findByRole("link", { name: "Deck build" });
    // Straight to the last column, skipping the one between
    const doneColumn = screen.getByRole("region", { name: "Completed" });
    const cardElement = deck.closest("[draggable='true']");
    if (cardElement === null) throw new Error("no card");
    fireEvent.dragStart(cardElement, { dataTransfer: { setData: vi.fn() } });
    fireEvent.dragOver(doneColumn);
    fireEvent.drop(doneColumn);

    await waitFor(() => {
      expect(sent).toEqual({ stageId: completed.id, version: 2 });
    });
    expect(await screen.findByText("Project status: Completed")).toBeInTheDocument();
  });

  it("are listed in a table with their customer and status", async () => {
    mockApi({
      ...common,
      "GET /api/v1/projects": {
        body: page([card(), card({ id: "p-2", name: "Fence", stage: completed })]),
      },
    });
    renderApp("/projects?view=table");

    expect(await screen.findByRole("link", { name: "Deck build" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Fence" })).toBeInTheDocument();
    expect(screen.getAllByText("Aroha Smith")).toHaveLength(2);
    const fenceRow = screen.getByRole("link", { name: "Fence" }).closest("tr");
    if (fenceRow === null) throw new Error("no row");
    expect(within(fenceRow).getByText("Completed")).toBeInTheDocument();
  });

  it("show their details, the customer and the lead they were won from", async () => {
    mockApi({ ...common, "GET /api/v1/projects/p-1": { body: project() } });
    renderApp("/projects/p-1");

    expect(await screen.findByRole("heading", { name: "Deck build" })).toBeInTheDocument();
    expect(screen.getByText("Kauri deck")).toBeInTheDocument();
    expect(screen.getByText("1 Queen St")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Aroha Smith" })).toHaveAttribute(
      "href",
      "/customers/c-1",
    );
    expect(screen.getByRole("link", { name: "Won from a lead" })).toHaveAttribute(
      "href",
      "/leads/l-1",
    );
  });

  it("are handed over from the action bar, which has Xero only for roles that may invoice", async () => {
    let sent: unknown;
    mockApi({
      ...common,
      "GET /api/v1/members": { body: page([{ id: "u-2", name: "Kim Lee" }]) },
      "GET /api/v1/projects/board": {
        body: { completedSince: "2026-11-19T00:00:00Z", cardsPerColumn: 50, columns: [] },
      },
      "GET /api/v1/projects/p-1": { body: project() },
      "POST /api/v1/projects/p-1/hand-over": (body) => {
        sent = body;
        return { body: project({ owner: { id: "u-2", name: "Kim Lee" }, version: 3 }) };
      },
    });
    renderApp("/projects/p-1");
    const user = userEvent.setup();

    const rail = await screen.findByRole("complementary", { name: "Project actions" });
    expect(within(rail).queryByRole("button", { name: "Invoice" })).not.toBeInTheDocument();
    expect(within(rail).queryByRole("button", { name: "Quote" })).not.toBeInTheDocument();
    await user.click(within(rail).getByRole("button", { name: "Hand over" }));
    await user.click(await screen.findByRole("combobox", { name: "New owner" }));
    await user.click(await screen.findByRole("option", { name: "Kim Lee" }));
    await user.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Hand over" }));

    await waitFor(() => {
      expect(sent).toEqual({ toUserId: "u-2", version: 2 });
    });
    expect(await screen.findByText("Project handed over to Kim Lee")).toBeInTheDocument();
    // The member sees only their own records, so the project is out of reach: back to the list
    expect(await screen.findByRole("heading", { name: "Projects" })).toBeInTheDocument();
  });

  it("show when a project was completed, and a missing project as an error", async () => {
    mockApi({
      ...common,
      "GET /api/v1/projects/p-1": {
        body: project({ stage: completed, completedAt: "2026-12-19T01:00:00Z" }),
      },
      "GET /api/v1/projects/p-2": { status: 404, body: { status: 404, code: "NOT_FOUND" } },
    });
    const first = renderApp("/projects/p-1");
    expect(await screen.findByText("Completed on 19/12/2026")).toBeInTheDocument();
    first.unmount();

    renderApp("/projects/p-2");
    expect(await screen.findByRole("alert")).toBeInTheDocument();
  });

  it("need a customer and a name before a new project is sent", async () => {
    const fetchMock = mockApi({
      ...common,
      "GET /api/v1/projects/board": {
        body: { completedSince: "2026-11-19T00:00:00Z", cardsPerColumn: 50, columns: [] },
      },
    });
    renderApp("/projects?new=1");
    const user = userEvent.setup();

    await user.click(await screen.findByRole("button", { name: "Save" }));

    expect(await screen.findByText("Choose a customer")).toBeInTheDocument();
    expect(screen.getByText("Enter a name for the project")).toBeInTheDocument();
    expect(fetchMock.mock.calls.some(([, init]) => init?.method === "POST")).toBe(false);
  });
});
