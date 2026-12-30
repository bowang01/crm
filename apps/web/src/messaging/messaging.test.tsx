import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import type {
  MessageTemplateResponse,
  ProjectResponse,
  SentMessageResponse,
  SessionResponse,
} from "../api/generated/model";
import { abc, mockApi, problem, sessionIn, tom } from "../test/mockApi";
import { renderApp } from "../test/renderApp";

afterEach(() => {
  vi.unstubAllGlobals();
});

const page = <T,>(items: T[]) => ({ items, page: 1, pageSize: 100, total: items.length });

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

const template = (extra: Partial<MessageTemplateResponse> = {}): MessageTemplateResponse => ({
  id: "m-1",
  channel: "EMAIL",
  name: "Quote follow-up",
  subject: "Your quote",
  body: "Hi {name}, just checking in.",
  version: 0,
  ...extra,
});

describe("message templates", () => {
  it("lists the templates and adds an email template", async () => {
    let created: unknown;
    mockApi({
      "GET /api/v1/session": { body: adminSession() },
      "GET /api/v1/message-templates?channel=EMAIL&pageSize=100": { body: page([template()]) },
      "POST /api/v1/message-templates": (body) => {
        created = body;
        return { status: 201, body: template({ id: "m-2", name: "Thanks" }) };
      },
    });
    renderApp("/settings/templates");

    expect(await screen.findByText("Quote follow-up")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Add template" }));
    await userEvent.type(await screen.findByLabelText(/^Name/), "Thanks");
    await userEvent.type(screen.getByLabelText(/^Subject/), "Thank you");
    await userEvent.type(screen.getByRole("textbox", { name: "Message" }), "Thanks for your time");
    await userEvent.click(screen.getByRole("button", { name: "Save" }));

    await waitFor(() => {
      expect(created).toEqual({
        channel: "EMAIL",
        name: "Thanks",
        subject: "Thank you",
        bodyHtml: "<p>Thanks for your time</p>",
      });
    });
  });

  it("shows that a name is already used", async () => {
    mockApi({
      "GET /api/v1/session": { body: adminSession() },
      "GET /api/v1/message-templates?channel=EMAIL&pageSize=100": { body: page([]) },
      "POST /api/v1/message-templates": problem(409, "NAME_TAKEN"),
    });
    renderApp("/settings/templates");

    await userEvent.click(await screen.findByRole("button", { name: "Add template" }));
    await userEvent.type(await screen.findByLabelText(/^Name/), "Thanks");
    await userEvent.type(screen.getByLabelText(/^Subject/), "Thank you");
    await userEvent.type(screen.getByRole("textbox", { name: "Message" }), "Thanks");
    await userEvent.click(screen.getByRole("button", { name: "Save" }));

    expect(await screen.findByText("This name is already used")).toBeInTheDocument();
  });
});

describe("sending from a record", () => {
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
  const sent: SentMessageResponse = {
    id: "s-1",
    channel: "EMAIL",
    to: "aroha@example.com",
    subject: "Your quote",
    body: "Hi Aroha",
    status: "DELIVERED",
    sender: { id: tom.id, name: tom.displayName },
    createdAt: "2026-12-19T22:00:00Z",
  };
  const base = {
    "GET /api/v1/session": { body: sessionIn(abc, [abc]) },
    "GET /api/v1/projects/p-1": { body: project },
    "GET /api/v1/lifecycle-stages": { body: [] },
    "GET /api/v1/tasks?projectId=p-1&pageSize=100": { body: page([]) },
    "GET /api/v1/activities?projectId=p-1&pageSize=100": { body: page([]) },
    "GET /api/v1/meetings?projectId=p-1&pageSize=100": { body: page([]) },
    "GET /api/v1/attachments?projectId=p-1&pageSize=100": { body: page([]) },
  };

  it("shows what was sent with its delivery state in the rail's activity drawer", async () => {
    mockApi({ ...base, "GET /api/v1/messages?projectId=p-1&pageSize=100": { body: page([sent]) } });
    renderApp("/projects/p-1");

    const rail = await screen.findByRole("complementary", { name: "Project actions" });
    await userEvent.click(within(rail).getByRole("button", { name: /^Activity/ }));
    expect(await screen.findByText("Your quote")).toBeInTheDocument();
    expect(screen.getByText("Delivered")).toBeInTheDocument();
  });

  it("fills a template and sends an email", async () => {
    let body: unknown;
    mockApi({
      ...base,
      "GET /api/v1/messages?projectId=p-1&pageSize=100": { body: page([]) },
      "GET /api/v1/messages/context?projectId=p-1": { body: { email: "aroha@example.com" } },
      "GET /api/v1/message-templates?channel=EMAIL&pageSize=100": { body: page([template()]) },
      "GET /api/v1/message-templates/m-1/filled?projectId=p-1": {
        body: {
          subject: "Your quote",
          body: "Hi Aroha, just checking in.",
          bodyHtml: "<p>Hi Aroha, just checking in.</p>",
        },
      },
      "GET /api/v1/me/signature": { body: { images: [] } },
      "POST /api/v1/messages/email": (sentBody) => {
        body = sentBody;
        return { status: 201, body: sent };
      },
    });
    renderApp("/projects/p-1");

    await userEvent.click(await screen.findByRole("button", { name: "Email" }));
    expect(await screen.findByDisplayValue("aroha@example.com")).toBeInTheDocument();
    await userEvent.click(screen.getByPlaceholderText("Start from a template"));
    await userEvent.click(await screen.findByRole("option", { name: "Quote follow-up" }));
    expect(await screen.findByText("Hi Aroha, just checking in.")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Send" }));

    await waitFor(() => {
      expect(body).toEqual({
        projectId: "p-1",
        to: "aroha@example.com",
        subject: "Your quote",
        bodyHtml: "<p>Hi Aroha, just checking in.</p>",
      });
    });
  });

  it("asks for a valid email address before sending", async () => {
    mockApi({
      ...base,
      "GET /api/v1/messages?projectId=p-1&pageSize=100": { body: page([]) },
      "GET /api/v1/messages/context?projectId=p-1": { body: {} },
      "GET /api/v1/message-templates?channel=EMAIL&pageSize=100": { body: page([]) },
    });
    renderApp("/projects/p-1");

    await userEvent.click(await screen.findByRole("button", { name: "Email" }));
    await userEvent.type(await screen.findByRole("textbox", { name: /^To\b/ }), "not-an-email");
    await userEvent.click(screen.getByRole("button", { name: "Send" }));

    expect(await screen.findByText("Enter a valid email address")).toBeInTheDocument();
  });
});
