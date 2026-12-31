import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { AttachmentResponse, ProjectResponse } from "../api/generated/model";
import { abc, mockApi, pathOf, problem, searchOf, sessionIn, tom } from "../test/mockApi";
import { renderApp } from "../test/renderApp";

afterEach(() => {
  vi.unstubAllGlobals();
});

const page = <T,>(items: T[]) => ({ items, page: 1, pageSize: 100, total: items.length });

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

const file = (extra: Partial<AttachmentResponse> = {}): AttachmentResponse => ({
  id: "f-1",
  fileName: "Signed quote.pdf",
  contentType: "application/pdf",
  sizeBytes: 250_000,
  hasThumbnail: false,
  customerId: "c-1",
  projectId: "p-1",
  uploadedBy: { id: tom.id, name: tom.displayName },
  canDelete: true,
  createdAt: "2026-12-18T22:00:00Z",
  version: 0,
  ...extra,
});

const common = {
  "GET /api/v1/session": { body: sessionIn(abc, [abc]) },
  "GET /api/v1/members": { body: page([{ id: tom.id, name: tom.displayName }]) },
  "GET /api/v1/projects/p-1": { body: project },
  "GET /api/v1/lifecycle-stages": { body: [] },
  "GET /api/v1/tasks?projectId=p-1&pageSize=100": { body: page([]) },
  "GET /api/v1/activities?projectId=p-1&pageSize=100": { body: page([]) },
  "GET /api/v1/meetings?projectId=p-1&pageSize=100": { body: page([]) },
};

const LIST = "GET /api/v1/attachments?projectId=p-1&pageSize=100";

describe("files on a project", () => {
  it("lists every file with its preview and a download link, and deletes one", async () => {
    let deleted = false;
    mockApi({
      ...common,
      [LIST]: {
        body: page([
          file(),
          file({
            id: "f-2",
            fileName: "front.jpg",
            contentType: "image/jpeg",
            sizeBytes: 1_500_000,
            hasThumbnail: true,
            canDelete: false,
          }),
        ]),
      },
      "DELETE /api/v1/attachments/f-1": () => {
        deleted = true;
        return { status: 204 };
      },
    });
    renderApp("/projects/p-1");

    expect(await screen.findByText("Signed quote.pdf")).toBeInTheDocument();
    expect(screen.getByText(/250 kB, Tom Baker/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Download: Signed quote.pdf/ })).toHaveAttribute(
      "href",
      "/api/v1/attachments/f-1/content",
    );
    expect(screen.getByRole("img", { name: "front.jpg" })).toHaveAttribute(
      "src",
      "/api/v1/attachments/f-2/thumbnail",
    );
    // Only what the member may delete has a delete button
    expect(screen.queryByRole("button", { name: /Delete: front.jpg/ })).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: /Delete: Signed quote.pdf/ }));
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByText("Delete Signed quote.pdf?")).toBeInTheDocument();
    await userEvent.click(within(dialog).getByRole("button", { name: "Delete" }));
    await waitFor(() => {
      expect(deleted).toBe(true);
    });
  });

  it("uploads each chosen file in its own request and tells what happened", async () => {
    const fetchMock = mockApi({
      ...common,
      [LIST]: { body: page([]) },
      "POST /api/v1/attachments?projectId=p-1": { status: 201, body: file() },
    });
    renderApp("/projects/p-1");
    expect(await screen.findByText("No files yet")).toBeInTheDocument();

    const input = document.querySelector<HTMLInputElement>('input[type="file"]');
    if (input === null) throw new Error("No file input");
    await userEvent.upload(input, [
      new File(["%PDF-1.7"], "quote.pdf", { type: "application/pdf" }),
      new File(["%PDF-1.7"], "plan.pdf", { type: "application/pdf" }),
    ]);

    expect(await screen.findByText("2 files uploaded")).toBeInTheDocument();
    const uploads = fetchMock.mock.calls.filter(
      ([input, init]) =>
        init?.method === "POST" &&
        pathOf(input) === "/api/v1/attachments" &&
        searchOf(input) === "?projectId=p-1",
    );
    expect(uploads).toHaveLength(2);
    const sent = uploads.map(([, init]) => {
      const form = init?.body as FormData;
      return (form.get("file") as File).name;
    });
    expect(sent).toEqual(["quote.pdf", "plan.pdf"]);
  });

  it("does not send a file over 20 MB and shows the reason from the server for a refused one", async () => {
    const fetchMock = mockApi({
      ...common,
      [LIST]: { body: page([]) },
      "POST /api/v1/attachments?projectId=p-1": problem(415, "FILE_TYPE_NOT_ALLOWED"),
    });
    renderApp("/projects/p-1");
    expect(await screen.findByText("No files yet")).toBeInTheDocument();
    const input = document.querySelector<HTMLInputElement>('input[type="file"]');
    if (input === null) throw new Error("No file input");

    const big = new File(["x"], "big.pdf", { type: "application/pdf" });
    Object.defineProperty(big, "size", { value: 21 * 1024 * 1024 });
    await userEvent.upload(input, big);
    expect(await screen.findByText(/big.pdf: This file is bigger than 20 MB/)).toBeInTheDocument();
    expect(fetchMock.mock.calls.some(([, init]) => init?.method === "POST")).toBe(false);

    await userEvent.upload(input, new File(["x"], "run.pdf", { type: "application/pdf" }));
    expect(
      await screen.findByText(/run.pdf: This type of file is not allowed/),
    ).toBeInTheDocument();
    expect(screen.queryByText(/files? uploaded/)).not.toBeInTheDocument();
  });
});
