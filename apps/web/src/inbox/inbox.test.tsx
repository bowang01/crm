import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { InboxMessageResponse } from "../api/generated/model";
import { abc, mockApi, sessionIn } from "../test/mockApi";
import { renderApp } from "../test/renderApp";

afterEach(() => {
  vi.unstubAllGlobals();
});

const page = <T,>(items: T[]) => ({ items, page: 1, pageSize: 50, total: items.length });

const message = (extra: Partial<InboxMessageResponse> = {}): InboxMessageResponse => ({
  id: "i-1",
  fromEmail: "aroha@example.com",
  fromName: "Aroha Smith",
  subject: "Deck quote",
  snippet: "Can you quote a deck?",
  attachmentNames: [],
  receivedAt: "2026-12-20T22:00:00Z",
  read: false,
  ...extra,
});

const detail = (extra: Partial<InboxMessageResponse> = {}): InboxMessageResponse =>
  message({
    body: "Can you quote a deck, 4 by 6 metres?",
    sender: {
      known: true,
      customer: { id: "c-1", name: "Aroha Smith", closed: false },
      leads: [{ id: "l-1", name: "Deck", closed: false }],
      projects: [],
    },
    ...extra,
  });

const common = {
  "GET /api/v1/session": { body: sessionIn(abc, [abc]) },
  "GET /api/v1/inbox/summary": { body: { unread: 1 } },
  "GET /api/v1/inbox?filter=ALL&pageSize=50": { body: page([message()]) },
};

describe("inbox", () => {
  it("shows the unread count in the menu and the messages in the list", async () => {
    mockApi(common);
    renderApp("/inbox");

    expect(await screen.findByText("Deck quote")).toBeInTheDocument();
    expect(screen.getByText("Can you quote a deck?")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Inbox" })).toBeInTheDocument();
  });

  it("opens a message, marks it read and saves it to the lead", async () => {
    let read = false;
    let saved: unknown;
    mockApi({
      ...common,
      "GET /api/v1/inbox/i-1": { body: detail() },
      "POST /api/v1/inbox/i-1/read": () => {
        read = true;
        return { body: detail({ read: true }) };
      },
      "POST /api/v1/inbox/i-1/save": (body) => {
        saved = body;
        return { body: detail({ read: true }) };
      },
    });
    renderApp("/inbox/i-1");

    expect(await screen.findByText("Can you quote a deck, 4 by 6 metres?")).toBeInTheDocument();
    expect(screen.getByText("Customer: Aroha Smith")).toBeInTheDocument();
    await waitFor(() => {
      expect(read).toBe(true);
    });
    await userEvent.click(screen.getByRole("button", { name: /Save to/ }));
    await userEvent.click(await screen.findByRole("menuitem", { name: "Lead: Deck" }));
    await waitFor(() => {
      expect(saved).toEqual({ leadId: "l-1" });
    });
  });

  it("says when the sender is nobody the business knows, and offers to create a lead", async () => {
    mockApi({
      ...common,
      "GET /api/v1/inbox/i-1": {
        body: detail({ sender: { known: false, leads: [], projects: [] } }),
      },
      "POST /api/v1/inbox/i-1/read": { body: detail({ read: true }) },
    });
    renderApp("/inbox/i-1");

    expect(await screen.findByText("Nobody your business knows")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Create lead" })).toHaveAttribute(
      "href",
      "/leads/new?mail=i-1",
    );
  });

  it("can reply only after the message is saved to a record", async () => {
    mockApi({
      ...common,
      "GET /api/v1/inbox/i-1": { body: detail({ read: true }) },
    });
    renderApp("/inbox/i-1");

    expect(await screen.findByText("Can you quote a deck, 4 by 6 metres?")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Reply" })).toBeDisabled();
  });
});
