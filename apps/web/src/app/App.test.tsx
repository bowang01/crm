import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { renderApp } from "../test/renderApp";

describe("app shell", () => {
  it("shows the app name, navigation and home page", async () => {
    renderApp("/");

    expect(screen.getByRole("heading", { name: "Fernwork CRM" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Home" })).toBeInTheDocument();
    expect(await screen.findByRole("heading", { name: "Welcome" })).toBeInTheDocument();
  });

  it("shows a not-found page for unknown paths, with a way back home", async () => {
    renderApp("/does-not-exist");

    expect(await screen.findByRole("heading", { name: "Page not found" })).toBeInTheDocument();

    await userEvent.click(screen.getByRole("link", { name: "Back to home" }));

    expect(await screen.findByRole("heading", { name: "Welcome" })).toBeInTheDocument();
  });
});
