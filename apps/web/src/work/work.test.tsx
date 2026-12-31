import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { MeetingResponse, ProjectResponse, TaskResponse } from "../api/generated/model";
import { abc, mockApi, sessionIn, tom } from "../test/mockApi";
import { renderApp } from "../test/renderApp";

afterEach(() => {
  vi.unstubAllGlobals();
});

const page = <T,>(items: T[]) => ({ items, page: 1, pageSize: 100, total: items.length });

const task = (extra: Partial<TaskResponse> = {}): TaskResponse => ({
  id: "k-1",
  title: "Call about the deck",
  status: "OPEN",
  group: "TODAY",
  dueDate: "2026-12-19",
  customerId: "c-1",
  customerName: "Aroha Smith",
  lead: { id: "l-1", name: "Deck" },
  assignee: { id: tom.id, name: tom.displayName },
  canEdit: true,
  createdAt: "2026-12-18T22:00:00Z",
  version: 1,
  ...extra,
});

const common = {
  "GET /api/v1/session": { body: sessionIn(abc, [abc]) },
  "GET /api/v1/members": { body: page([{ id: tom.id, name: tom.displayName }]) },
};

describe("my tasks", () => {
  it("groups open tasks by due date and marks one done", async () => {
    let sent: unknown;
    mockApi({
      ...common,
      "GET /api/v1/tasks?status=OPEN&pageSize=100": {
        body: page([
          task(),
          task({
            id: "k-2",
            title: "Order timber",
            group: "OVERDUE",
            dueDate: "2026-12-10",
            lead: undefined,
          }),
          task({ id: "k-3", title: "Tidy the files", group: "NONE", dueDate: undefined }),
        ]),
      },
      "PUT /api/v1/tasks/k-1/status": (body) => {
        sent = body;
        return { body: task({ status: "DONE", version: 2 }) };
      },
    });
    renderApp("/tasks");

    const overdue = (await screen.findByRole("heading", { name: /Overdue/ })).closest("div");
    expect(overdue).not.toBeNull();
    expect(within(overdue as HTMLElement).getByText("Order timber")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: /Today/ })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: /No due date/ })).toBeInTheDocument();
    expect(screen.getAllByText("Aroha Smith · Deck")).toHaveLength(2);

    await userEvent.click(
      screen.getByRole("checkbox", { name: "Mark Call about the deck as done" }),
    );
    await waitFor(() => {
      expect(sent).toEqual({ status: "DONE", version: 1 });
    });
  });

  it("says when nothing is open", async () => {
    mockApi({ ...common, "GET /api/v1/tasks?status=OPEN&pageSize=100": { body: page([]) } });
    renderApp("/tasks");
    expect(await screen.findByText(/Nothing to do/)).toBeInTheDocument();
  });
});

describe("work on a project", () => {
  it("adds a task and logs an activity", async () => {
    let newTask: unknown;
    let newActivity: unknown;
    const project: ProjectResponse = {
      id: "p-1",
      name: "Deck build",
      customer: { id: "c-1", name: "Aroha Smith", mayOpen: true },
      stage: { id: "ps-1", name: "Planned", color: "blue", completed: false },
      owner: { id: tom.id, name: tom.displayName },
      createdAt: "2026-12-18T22:00:00Z",
      updatedAt: "2026-12-18T22:00:00Z",
      version: 1,
    };
    mockApi({
      ...common,
      "GET /api/v1/projects/p-1": { body: project },
      "GET /api/v1/lifecycle-stages": { body: [] },
      "GET /api/v1/tasks?projectId=p-1&pageSize=100": { body: page([]) },
      "GET /api/v1/activities?projectId=p-1&pageSize=100": { body: page([]) },
      "GET /api/v1/meetings?projectId=p-1&pageSize=100": { body: page([]) },
      "POST /api/v1/tasks": (body) => {
        newTask = body;
        return { status: 201, body: task() };
      },
      "POST /api/v1/activities": (body) => {
        newActivity = body;
        return {
          status: 201,
          body: {
            id: "a-1",
            type: "CALL",
            content: "Agreed the colour",
            occurredAt: "2026-12-19T01:00:00Z",
            customerId: "c-1",
            canEdit: true,
            createdAt: "2026-12-19T01:00:00Z",
            version: 0,
          },
        };
      },
    });
    renderApp("/projects/p-1");

    expect(await screen.findByText("No tasks yet")).toBeInTheDocument();
    // Beside the rail the page has no activity card; the rail's drawer lists them
    expect(screen.queryByText("Nothing logged yet")).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Add task" }));
    await userEvent.type(
      await screen.findByRole("textbox", { name: /Task|Enter|title/i }),
      "Order stain",
    );
    await userEvent.click(screen.getByRole("button", { name: "Save" }));
    await waitFor(() => {
      expect(newTask).toMatchObject({ projectId: "p-1", title: "Order stain", assigneeId: tom.id });
    });

    await userEvent.click(screen.getByRole("button", { name: "Call" }));
    await userEvent.type(
      await screen.findByRole("textbox", { name: /What happened/ }),
      "Agreed the colour",
    );
    await userEvent.click(screen.getByRole("button", { name: "Save" }));
    await waitFor(() => {
      expect(newActivity).toEqual({ projectId: "p-1", type: "CALL", content: "Agreed the colour" });
    });
  });
});

describe("meetings on a project", () => {
  it("lists a planned meeting and saves its result", async () => {
    let sent: unknown;
    const meeting: MeetingResponse = {
      id: "m-1",
      type: "SITE",
      title: "Measure the deck",
      startsAt: "2026-12-20T01:00:00Z",
      durationMinutes: 45,
      attendees: [],
      state: "PLANNED",
      calendarSyncState: "NONE",
      customerId: "c-1",
      owner: { id: tom.id, name: tom.displayName },
      canEdit: true,
      createdAt: "2026-12-18T22:00:00Z",
      version: 3,
    };
    mockApi({
      ...common,
      "GET /api/v1/projects/p-2": {
        body: {
          id: "p-2",
          name: "Fence",
          customer: { id: "c-1", name: "Aroha Smith", mayOpen: true },
          stage: { id: "ps-1", name: "Planned", color: "blue", completed: false },
          owner: { id: tom.id, name: tom.displayName },
          createdAt: "2026-12-18T22:00:00Z",
          updatedAt: "2026-12-18T22:00:00Z",
          version: 1,
        } satisfies ProjectResponse,
      },
      "GET /api/v1/lifecycle-stages": { body: [] },
      "GET /api/v1/tasks?projectId=p-2&pageSize=100": { body: page([]) },
      "GET /api/v1/activities?projectId=p-2&pageSize=100": { body: page([]) },
      "GET /api/v1/meetings?projectId=p-2&pageSize=100": { body: page([meeting]) },
      "POST /api/v1/meetings/m-1/result": (body) => {
        sent = body;
        return { body: { ...meeting, state: "DONE", version: 4 } };
      },
    });
    renderApp("/projects/p-2");

    expect(await screen.findByText("Measure the deck")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Actions for Measure the deck" }));
    await userEvent.click(await screen.findByRole("menuitem", { name: "Save result" }));
    await userEvent.type(
      await screen.findByRole("textbox", { name: /What came out of it/ }),
      "Measured 4 by 6",
    );
    await userEvent.click(screen.getByRole("button", { name: "Save result" }));
    await waitFor(() => {
      expect(sent).toEqual({ content: "Measured 4 by 6", version: 3 });
    });
  });
});
