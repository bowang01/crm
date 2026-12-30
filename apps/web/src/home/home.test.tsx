import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import type {
  LeadSummaryResponse,
  MeetingResponse,
  NotificationResponse,
  TaskResponse,
} from "../api/generated/model";
import { abc, mockApi, pathOf, searchOf, sessionIn, tom } from "../test/mockApi";
import { renderApp } from "../test/renderApp";

afterEach(() => {
  vi.unstubAllGlobals();
});

const page = <T,>(items: T[]) => ({ items, page: 1, pageSize: 100, total: items.length });

const summary: LeadSummaryResponse = {
  openQuotesAmount: 12500,
  openQuotesCount: 3,
  wonThisMonthAmount: 4000,
  wonThisMonthCount: 1,
  wonCount: 3,
  lostCount: 1,
  stages: [
    { id: "s-1", name: "New", color: "blue", count: 2, amount: 0 },
    { id: "s-2", name: "Quoted", color: "grape", count: 3, amount: 12500 },
  ],
  followUpCount: 7,
  followUps: [
    {
      reason: "CLOSE_DATE_MISSED",
      lead: {
        id: "l-1",
        name: "Deck for Aroha",
        personName: "Aroha Smith",
        stage: { id: "s-2", name: "Quoted", color: "grape", needsQuote: true },
        source: { id: "so-1", name: "Email" },
        hasQuote: true,
        expectedCloseDate: "2026-12-01",
        privacyNoticeStatus: "NOT_REQUIRED",
        createdAt: "2026-11-01T00:00:00Z",
        version: 1,
      },
    },
    {
      reason: "WAITING",
      lead: {
        id: "l-2",
        name: "Fence for Ben",
        personName: "Ben Cooper",
        stage: { id: "s-1", name: "New", color: "blue", needsQuote: false },
        source: { id: "so-1", name: "Email" },
        hasQuote: false,
        privacyNoticeStatus: "NOT_REQUIRED",
        createdAt: "2026-12-10T00:00:00Z",
        version: 1,
      },
    },
  ],
};

const task = (extra: Partial<TaskResponse> = {}): TaskResponse => ({
  id: "k-1",
  title: "Call about the deck",
  status: "OPEN",
  group: "TODAY",
  dueDate: "2026-12-19",
  customerId: "c-1",
  customerName: "Aroha Smith",
  assignee: { id: tom.id, name: tom.displayName },
  canEdit: true,
  createdAt: "2026-12-18T22:00:00Z",
  version: 1,
  ...extra,
});

const meeting = (extra: Partial<MeetingResponse> = {}): MeetingResponse => ({
  id: "m-1",
  type: "SITE",
  title: "Measure the deck",
  startsAt: "2020-01-01T01:00:00Z",
  durationMinutes: 60,
  attendees: [],
  state: "PLANNED",
  calendarSyncState: "NONE",
  customerId: "c-1",
  customerName: "Aroha Smith",
  canEdit: true,
  createdAt: "2019-12-01T00:00:00Z",
  version: 1,
  ...extra,
});

const common = {
  "GET /api/v1/session": { body: sessionIn(abc, [abc]) },
  "GET /api/v1/notifications/unread-count": { body: { count: 2 } },
};

describe("planning a meeting from the calendar", () => {
  it("starts on the chosen day and needs the customer it is for", async () => {
    const fetchMock = mockApi({
      ...common,
      "GET /api/v1/leads/summary": { body: summary },
      "GET /api/v1/tasks?status=OPEN&pageSize=100": { body: page([]) },
      "GET /api/v1/customers": { body: page([]) },
    });
    renderApp("/");

    await userEvent.click(
      await screen.findByRole("button", { name: "Plan a meeting on this day" }),
    );
    expect(await screen.findByRole("dialog", { name: "Plan meeting" })).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText(/^Title/), "Measure the deck");
    await userEvent.click(screen.getByRole("button", { name: "Save" }));

    expect(await screen.findByText("Choose the customer the meeting is for")).toBeInTheDocument();
    const posts = fetchMock.mock.calls.filter(([, init]) => init?.method === "POST");
    expect(posts).toHaveLength(0);
  });
});

describe("home page", () => {
  it("shows the lead figures, the follow-ups, the meetings waiting for a result and the tasks due", async () => {
    const fetchMock = mockApi({
      ...common,
      "GET /api/v1/leads/summary": { body: summary },
      "GET /api/v1/tasks?status=OPEN&pageSize=100": {
        body: page([task(), task({ id: "k-2", title: "Order timber", group: "LATER" })]),
      },
    });
    renderApp("/");

    expect((await screen.findAllByText("$12,500.00")).length).toBe(2);
    expect(screen.getByText("$4,000.00")).toBeInTheDocument();
    expect(screen.getByText("75%")).toBeInTheDocument();
    expect(screen.getByText("3 won, 1 lost")).toBeInTheDocument();
    expect(screen.getByText("No quotes")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Needs follow-up (7)" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Deck for Aroha" })).toHaveAttribute(
      "href",
      "/leads/l-1",
    );
    expect(screen.getByText(/Expected to close 01\/12\/2026/)).toBeInTheDocument();
    expect(screen.getByText(/Waiting since 10\/12\/2026/)).toBeInTheDocument();
    expect(screen.getByText("5 more.")).toBeInTheDocument();
    // Only overdue and today's tasks are listed
    expect(await screen.findByText("Call about the deck")).toBeInTheDocument();
    expect(screen.queryByText("Order timber")).not.toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Tasks due (1)" })).toBeInTheDocument();
    // The calendar asks for a period of meetings, in ISO times
    await waitFor(() => {
      const calls = fetchMock.mock.calls.map(([input]) => pathOf(input) + searchOf(input));
      expect(calls.some((url) => url.startsWith("/api/v1/meetings?from="))).toBe(true);
    });
  });

  it("lists only the planned meetings that have ended without a result", async () => {
    const soon = new Date(Date.now() + 60 * 60 * 1000).toISOString();
    mockApi({
      ...common,
      "GET /api/v1/leads/summary": { body: { ...summary, followUps: [], followUpCount: 0 } },
      "GET /api/v1/tasks?status=OPEN&pageSize=100": { body: page([]) },
    });
    const fetchMock = vi.mocked(globalThis.fetch);
    // Any meetings query: one old planned meeting and one a little later today
    vi.stubGlobal(
      "fetch",
      vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
        const url = pathOf(input);
        if (url.includes("/api/v1/meetings")) {
          return Promise.resolve(
            new Response(
              JSON.stringify(
                page([meeting(), meeting({ id: "m-2", title: "Quote visit", startsAt: soon })]),
              ),
              { status: 200, headers: { "Content-Type": "application/json" } },
            ),
          );
        }
        return fetchMock(input, init);
      }),
    );
    renderApp("/");

    const panel = (
      await screen.findByRole("heading", { name: "Meetings waiting for a result (1)" })
    ).closest("div.mantine-Paper-root");
    expect(panel).not.toBeNull();
    const inPanel = within(panel as HTMLElement);
    expect(inPanel.getByText("Measure the deck")).toBeInTheDocument();
    // A meeting still ahead today shows in the calendar only
    expect(inPanel.queryByText("Quote visit")).not.toBeInTheDocument();
    expect(inPanel.getByRole("button", { name: "Save result" })).toBeInTheDocument();
  });

  it("lists the first five tasks due and links to My tasks for the rest", async () => {
    mockApi({
      ...common,
      "GET /api/v1/leads/summary": { body: summary },
      "GET /api/v1/tasks?status=OPEN&pageSize=100": {
        body: page(
          Array.from({ length: 7 }, (_, index) =>
            task({ id: `k-${String(index)}`, title: `Due task ${String(index + 1)}` }),
          ),
        ),
      },
    });
    renderApp("/");

    expect(await screen.findByRole("heading", { name: "Tasks due (7)" })).toBeInTheDocument();
    expect(screen.getByText("Due task 5")).toBeInTheDocument();
    expect(screen.queryByText("Due task 6")).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: "2 more in My tasks" })).toHaveAttribute(
      "href",
      "/tasks",
    );
  });

  it("says so when there is nothing to follow up and nothing due", async () => {
    mockApi({
      ...common,
      "GET /api/v1/leads/summary": {
        body: {
          ...summary,
          openQuotesCount: 0,
          openQuotesAmount: 0,
          wonCount: 0,
          lostCount: 0,
          followUps: [],
          followUpCount: 0,
        },
      },
      "GET /api/v1/tasks?status=OPEN&pageSize=100": { body: page([]) },
    });
    renderApp("/");

    expect(await screen.findByText("Nothing to follow up. Good work.")).toBeInTheDocument();
    expect(screen.getByText("No won or lost leads yet")).toBeInTheDocument();
    expect(await screen.findByText("Nothing due today. Enjoy it.")).toBeInTheDocument();
  });

  it("shows an error with a retry when the figures cannot be loaded", async () => {
    mockApi({
      ...common,
      "GET /api/v1/leads/summary": { status: 403, body: { status: 403, code: "FORBIDDEN" } },
    });
    renderApp("/");

    expect(await screen.findByRole("button", { name: "Try again" })).toBeInTheDocument();
  });
});

const notification = (extra: Partial<NotificationResponse> = {}): NotificationResponse => ({
  id: "n-1",
  type: "MENTION",
  entityType: "LEAD",
  entityId: "l-1",
  recordName: "Deck for Aroha",
  read: false,
  createdAt: "2026-12-19T01:00:00Z",
  ...extra,
});

describe("notifications", () => {
  it("shows the unread count on the bell", async () => {
    mockApi({
      ...common,
      "GET /api/v1/leads/summary": { status: 403 },
    });
    renderApp("/");

    expect(await screen.findByRole("link", { name: "Notifications, 2 unread" })).toHaveAttribute(
      "href",
      "/notifications",
    );
  });

  it("lists notifications, marks one read and opens its record", async () => {
    let read = false;
    mockApi({
      ...common,
      "GET /api/v1/notifications?unreadOnly=false&page=1&pageSize=20": {
        body: page([
          notification(),
          notification({
            id: "n-2",
            type: "RECORD_ASSIGNED",
            entityType: "CUSTOMER",
            entityId: "c-1",
            recordName: "Aroha Smith",
            read: true,
          }),
          notification({
            id: "n-3",
            type: "TASK_DUE",
            entityType: "LEAD",
            entityId: "l-9",
            recordName: undefined,
          }),
        ]),
      },
      "POST /api/v1/notifications/n-1/read": () => {
        read = true;
        return { status: 204 };
      },
      "GET /api/v1/leads/l-1": { status: 404 },
    });
    renderApp("/notifications");

    expect(
      await screen.findByText("You were mentioned in a note on Deck for Aroha"),
    ).toBeInTheDocument();
    expect(screen.getByText("Aroha Smith was handed over to you")).toBeInTheDocument();
    expect(screen.getByText("Reminder: a record you can no longer open")).toBeInTheDocument();
    expect(screen.getAllByText("Unread")).toHaveLength(2);

    await userEvent.click(screen.getByText("You were mentioned in a note on Deck for Aroha"));

    await waitFor(() => {
      expect(read).toBe(true);
    });
    // The record page of the lead opens
    await waitFor(() => {
      expect(screen.queryByRole("heading", { name: "Notifications" })).not.toBeInTheDocument();
    });
  });

  it("marks all as read and has an empty state", async () => {
    let marked = false;
    mockApi({
      ...common,
      "GET /api/v1/notifications?unreadOnly=false&page=1&pageSize=20": { body: page([]) },
      "GET /api/v1/notifications?unreadOnly=true&page=1&pageSize=20": { body: page([]) },
      "POST /api/v1/notifications/read-all": () => {
        marked = true;
        return { status: 204 };
      },
    });
    renderApp("/notifications");

    expect(await screen.findByText("No notifications")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Mark all as read" }));
    await waitFor(() => {
      expect(marked).toBe(true);
    });
    await userEvent.click(screen.getByRole("switch", { name: "Unread only" }));
    expect(await screen.findByText("No unread notifications")).toBeInTheDocument();
  });
});
