import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { abc, mockApi, sessionIn } from "../test/mockApi";
import { renderApp } from "../test/renderApp";

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("app shell", () => {
  it("shows the business, navigation, user and home page", async () => {
    mockApi({ "GET /api/v1/session": { body: sessionIn(abc) } });
    renderApp("/");

    expect(
      await screen.findByRole("heading", { name: /^Good (morning|afternoon|evening), Tom$/ }),
    ).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Fernwork CRM" })).toHaveAttribute("href", "/");
    expect(screen.getByRole("link", { name: "Home" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Switch business" })).toHaveTextContent(
      "ABC Builders",
    );
    expect(screen.getByRole("button", { name: "Your account" })).toHaveTextContent("Tom Baker");
  });

  it("shows a not-found page for unknown paths, with a way back home", async () => {
    mockApi({ "GET /api/v1/session": { body: sessionIn(abc) } });
    renderApp("/does-not-exist");

    expect(await screen.findByRole("heading", { name: "Page not found" })).toBeInTheDocument();

    await userEvent.click(screen.getByRole("link", { name: "Back to home" }));

    expect(
      await screen.findByRole("heading", { name: /^Good (morning|afternoon|evening), Tom$/ }),
    ).toBeInTheDocument();
  });
});
