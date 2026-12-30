import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { ConversationResponse, ConversationSummaryResponse } from "../api/generated/model";
import { abc, mockApi, sessionIn } from "../test/mockApi";
import { renderApp } from "../test/renderApp";

afterEach(() => {
  vi.unstubAllGlobals();
});

const page = <T,>(items: T[]) => ({ items, page: 1, pageSize: 50, total: items.length });

const summary = (
  extra: Partial<ConversationSummaryResponse> = {},
): ConversationSummaryResponse => ({
  id: "c-9",
  outsideEmail: "aroha@example.com",
  outsideName: "Aroha Smith",
  subject: "Deck quote",
  snippet: "Can you quote a deck?",
  lastMessageAt: "2026-12-20T22:00:00Z",
  unreadCount: 1,
  inPool: false,
  ...extra,
});

const thread = (extra: Partial<ConversationResponse> = {}): ConversationResponse => ({
  id: "c-9",
  outsideEmail: "aroha@example.com",
  outsideName: "Aroha Smith",
  subject: "Deck quote",
  inPool: false,
  mayRead: true,
  mayReply: false,
  sender: {
    known: true,
    customer: { id: "c-1", name: "Aroha Smith", closed: false },
    leads: [{ id: "l-1", name: "Deck", closed: false }],
    projects: [],
  },
  messages: [
    {
      id: "m-1",
      direction: "RECEIVED",
      at: "2026-12-20T22:00:00Z",
      subject: "Deck quote",
      body: "Can you quote a deck, 4 by 6 metres?",
      attachmentNames: [],
      attachments: [],
      hasHtml: false,
      read: false,
    },
  ],
  messageTotal: 1,
  ...extra,
});

const linked = thread({
  linkedTo: { customerId: "c-1", leadId: "l-1" },
  mayReply: true,
  messages: [
    {
      id: "m-1",
      direction: "RECEIVED",
      at: "2026-12-20T22:00:00Z",
      body: "Can you quote a deck, 4 by 6 metres?",
      attachmentNames: [],
      attachments: [],
      hasHtml: false,
      read: true,
    },
    {
      id: "s-1",
      direction: "SENT",
      at: "2026-12-20T23:00:00Z",
      body: "Happy to, when suits?",
      attachmentNames: [],
      attachments: [],
      hasHtml: false,
      read: true,
      status: "DELIVERED",
      senderName: "Mere Tane",
    },
  ],
  messageTotal: 2,
});

const common = {
  "GET /api/v1/session": { body: sessionIn(abc, [abc]) },
  "GET /api/v1/inbox/summary": { body: { unread: 1 } },
  "GET /api/v1/inbox/conversations?list=ASSIGNED&filter=ALL&pageSize=50": {
    body: page([summary()]),
  },
};

describe("inbox", () => {
  it("shows the unread count in the menu and the conversations in the list", async () => {
    mockApi(common);
    renderApp("/inbox");

    expect(await screen.findByText("Deck quote")).toBeInTheDocument();
    expect(screen.getByText("Can you quote a deck?")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Inbox/ })).toBeInTheDocument();
  });

  it("opens a conversation, marks it read and links it to the lead", async () => {
    let read = false;
    let linkedTo: unknown;
    mockApi({
      ...common,
      "GET /api/v1/inbox/conversations/c-9": { body: thread() },
      "POST /api/v1/inbox/conversations/c-9/read": () => {
        read = true;
        return { body: thread() };
      },
      "POST /api/v1/inbox/conversations/c-9/link": (body) => {
        linkedTo = body;
        return { body: linked };
      },
    });
    renderApp("/inbox/c-9");

    expect(await screen.findByText("Can you quote a deck, 4 by 6 metres?")).toBeInTheDocument();
    expect(screen.getByText("Customer: Aroha Smith")).toBeInTheDocument();
    expect(screen.getByText("You can't reply to this conversation")).toBeInTheDocument();
    await waitFor(() => {
      expect(read).toBe(true);
    });
    await userEvent.click(screen.getByRole("button", { name: /Link to/ }));
    await userEvent.click(await screen.findByRole("menuitem", { name: "Lead: Deck" }));
    await waitFor(() => {
      expect(linkedTo).toEqual({ leadId: "l-1" });
    });
  });

  it("offers to convert the conversation of a stranger to a lead", async () => {
    mockApi({
      ...common,
      "GET /api/v1/inbox/conversations/c-9": {
        body: thread({ sender: { known: false, leads: [], projects: [] } }),
      },
      "POST /api/v1/inbox/conversations/c-9/read": { body: thread() },
    });
    renderApp("/inbox/c-9");

    expect(await screen.findByText("Nobody your business knows")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Convert to lead" })).toHaveAttribute(
      "href",
      "/leads/new?conversation=c-9",
    );
  });

  it("answers a linked conversation in place, from its lead", async () => {
    let sent: unknown;
    mockApi({
      ...common,
      "GET /api/v1/inbox/conversations/c-9": { body: linked },
      "GET /api/v1/me/signature": { body: { images: [] } },
      "GET /api/v1/message-templates?channel=EMAIL&pageSize=100": { body: page([]) },
      "POST /api/v1/messages/email": (body) => {
        sent = body;
        return { status: 201, body: { id: "s-2" } };
      },
    });
    renderApp("/inbox/c-9");

    expect(await screen.findByText("Happy to, when suits?")).toBeInTheDocument();
    expect(screen.getByText("Mere Tane")).toBeInTheDocument();
    await userEvent.type(await screen.findByRole("textbox", { name: "Reply" }), "Thursday works");
    await userEvent.click(screen.getByRole("button", { name: "Send" }));
    await waitFor(() => {
      expect(sent).toEqual({
        leadId: "l-1",
        conversationId: "c-9",
        to: "aroha@example.com",
        subject: "Re: Deck quote",
        bodyHtml: "<p>Thursday works</p>",
      });
    });
  });
});
