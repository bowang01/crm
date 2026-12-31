import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { AppProviders } from "../app/AppProviders";
import { createQueryClient } from "../app/queryClient";
import { mockApi } from "../test/mockApi";
import { readyToSign, withAdded, withoutItem, withRenamed, withTicked } from "./checklistItems";
import { ChecklistPanel } from "./ChecklistPanel";

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("checklist items", () => {
  const items = [
    { text: "Installed", done: true },
    { text: "Clean", done: false },
  ];

  it("lets the customer sign only when there is a check and every check is ticked", () => {
    expect(readyToSign([])).toBe(false);
    expect(readyToSign(items)).toBe(false);
    expect(readyToSign(withTicked(items, 1, true))).toBe(true);
  });

  it("changes one check without touching the others", () => {
    expect(withRenamed(items, 1, "Site clean")).toEqual([
      { text: "Installed", done: true },
      { text: "Site clean", done: false },
    ]);
    expect(withoutItem(items, 0)).toEqual([{ text: "Clean", done: false }]);
    expect(withAdded(items, "Tested")[2]).toEqual({ text: "Tested", done: false });
  });
});

describe("the checklist panel", () => {
  it("saves the whole list with its version when a check is ticked, and keeps signing locked until all are ticked", async () => {
    const user = userEvent.setup();
    const saved: unknown[] = [];
    mockApi({
      "GET /api/v1/projects/p-1/checklist": {
        body: {
          items: [
            { text: "Installed as quoted", done: false },
            { text: "Site left clean", done: false },
          ],
          saved: false,
          mayReopen: false,
          version: 0,
        },
      },
      "PUT /api/v1/projects/p-1/checklist": (body) => {
        saved.push(body);
        return {
          body: {
            items: [
              { text: "Installed as quoted", done: true },
              { text: "Site left clean", done: false },
            ],
            saved: true,
            mayReopen: false,
            version: 1,
          },
        };
      },
    });
    render(
      <AppProviders queryClient={createQueryClient()} env="test">
        <ChecklistPanel projectId="p-1" />
      </AppProviders>,
    );

    expect(await screen.findByRole("button", { name: "Customer signature" })).toBeDisabled();
    await user.click(await screen.findByRole("checkbox", { name: "Installed as quoted" }));

    await waitFor(() => {
      expect(saved).toEqual([
        {
          items: [
            { text: "Installed as quoted", done: true },
            { text: "Site left clean", done: false },
          ],
          version: 0,
        },
      ]);
    });
    expect(screen.getByRole("button", { name: "Customer signature" })).toBeDisabled();
  });

  it("renames a check with Enter, keeping the others, with cancel where the remove button was", async () => {
    const user = userEvent.setup();
    const saved: unknown[] = [];
    const items = [
      { text: "Installed as quoted", done: true },
      { text: "Site left clean", done: false },
    ];
    mockApi({
      "GET /api/v1/projects/p-1/checklist": {
        body: { items, saved: true, mayReopen: false, version: 3 },
      },
      "PUT /api/v1/projects/p-1/checklist": (body) => {
        saved.push(body);
        return { body: { ...(body as object), saved: true, mayReopen: false, version: 4 } };
      },
    });
    render(
      <AppProviders queryClient={createQueryClient()} env="test">
        <ChecklistPanel projectId="p-1" />
      </AppProviders>,
    );

    await screen.findByRole("checkbox", { name: "Site left clean" });
    const [, second] = screen.getAllByRole("button", { name: "Rename check" });
    if (second === undefined) throw new Error("no second check");
    await user.click(second);
    // The last button of the row is cancel, so a second click after saving never hits remove
    const row = screen
      .getByRole("textbox", { name: "Rename check" })
      .closest<HTMLElement>(".mantine-Group-root");
    if (row === null) throw new Error("no row");
    const buttons = within(row).getAllByRole("button");
    expect(buttons.map((button) => button.getAttribute("aria-label"))).toEqual(["Save", "Cancel"]);

    const input = screen.getByRole("textbox", { name: "Rename check" });
    await user.clear(input);
    await user.type(input, "Site swept{Enter}");

    await waitFor(() => {
      expect(saved).toEqual([
        {
          items: [
            { text: "Installed as quoted", done: true },
            { text: "Site swept", done: false },
          ],
          version: 3,
        },
      ]);
    });
    expect(await screen.findByRole("checkbox", { name: "Site swept" })).toBeInTheDocument();
    expect(screen.getByRole("checkbox", { name: "Installed as quoted" })).toBeInTheDocument();
  });

  it("shows a signed checklist as read only with who signed", async () => {
    mockApi({
      "GET /api/v1/projects/p-1/checklist": {
        body: {
          items: [{ text: "Installed as quoted", done: true }],
          signOff: {
            signerName: "Aroha Smith",
            signedAt: "2026-12-22T01:00:00Z",
            signatureFileId: "f-1",
          },
          saved: true,
          mayReopen: true,
          version: 3,
        },
      },
    });
    render(
      <AppProviders queryClient={createQueryClient()} env="test">
        <ChecklistPanel projectId="p-1" />
      </AppProviders>,
    );

    expect(await screen.findByText(/Aroha Smith/)).toBeInTheDocument();
    expect(screen.getByRole("checkbox", { name: "Installed as quoted" })).toBeDisabled();
    expect(screen.queryByRole("button", { name: "Remove check" })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Open again" })).toBeInTheDocument();
  });
});
