import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { abc, bodyOf, mockApi, pathOf, problem, sessionIn, xyz } from "../test/mockApi";
import { renderApp } from "../test/renderApp";

afterEach(() => {
  vi.unstubAllGlobals();
});

async function signIn(email = "tom@example.com", password = "secret") {
  await userEvent.type(await screen.findByLabelText(/Email/), email);
  await userEvent.type(screen.getByLabelText(/Password/), password);
  await userEvent.click(screen.getByRole("button", { name: "Sign in" }));
}

describe("signing in", () => {
  it("sends a signed-out user to the sign-in page", async () => {
    mockApi({ "GET /api/v1/session": problem(401, "UNAUTHORIZED") });
    renderApp("/");

    expect(await screen.findByRole("heading", { name: "Sign in" })).toBeInTheDocument();
  });

  it("offers the development accounts and signs in with one click", async () => {
    let signedIn = false;
    const fetchMock = mockApi({
      "GET /api/v1/session": () =>
        signedIn ? { body: sessionIn(abc, [abc]) } : problem(401, "UNAUTHORIZED"),
      "GET /api/v1/dev/accounts": {
        body: {
          password: "Dev-pass-1",
          accounts: [
            {
              email: "olivia@abc.example.com",
              name: "Olivia Reid",
              business: "ABC Builders",
              role: "Admin",
              active: true,
            },
            {
              email: "gary@abc.example.com",
              name: "Gary Holt",
              business: "ABC Builders",
              role: "Sales rep",
              team: "Wellington",
              active: false,
            },
          ],
        },
      },
      "POST /api/v1/auth/login": () => {
        signedIn = true;
        return { body: sessionIn(abc, [abc]) };
      },
    });
    renderApp("/sign-in");

    expect(
      await screen.findByRole("button", { name: "Sign in as Gary Holt at ABC Builders" }),
    ).toBeDisabled();
    await userEvent.click(
      screen.getByRole("button", { name: "Sign in as Olivia Reid at ABC Builders" }),
    );

    expect(
      await screen.findByRole("heading", { name: /^Good (morning|afternoon|evening), Tom$/ }),
    ).toBeInTheDocument();
    const loginCall = fetchMock.mock.calls.find(([url]) =>
      pathOf(url).endsWith("/api/v1/auth/login"),
    );
    expect(bodyOf(loginCall?.[1])).toEqual({
      email: "olivia@abc.example.com",
      password: "Dev-pass-1",
    });
  });

  it("shows no development accounts when the server gives none", async () => {
    mockApi({
      "GET /api/v1/session": problem(401, "UNAUTHORIZED"),
      "GET /api/v1/dev/accounts": { body: { accounts: [] } },
    });
    renderApp("/sign-in");

    expect(await screen.findByRole("heading", { name: "Sign in" })).toBeInTheDocument();
    expect(screen.queryByText("Quick sign-in")).not.toBeInTheDocument();
  });

  it("opens home after signing in with one business", async () => {
    let signedIn = false;
    const fetchMock = mockApi({
      "GET /api/v1/session": () =>
        signedIn ? { body: sessionIn(abc, [abc]) } : problem(401, "UNAUTHORIZED"),
      "POST /api/v1/auth/login": () => {
        signedIn = true;
        return { body: sessionIn(abc, [abc]) };
      },
    });
    renderApp("/sign-in");

    await signIn();

    expect(
      await screen.findByRole("heading", { name: /^Good (morning|afternoon|evening), Tom$/ }),
    ).toBeInTheDocument();
    const loginCall = fetchMock.mock.calls.find(([url]) =>
      pathOf(url).endsWith("/api/v1/auth/login"),
    );
    expect(bodyOf(loginCall?.[1])).toEqual({
      email: "tom@example.com",
      password: "secret",
    });
  });

  it("checks the fields before sending", async () => {
    const fetchMock = mockApi({ "GET /api/v1/session": problem(401, "UNAUTHORIZED") });
    renderApp("/sign-in");

    await signIn("not-an-email", "x");

    expect(await screen.findByText("Enter a valid email address")).toBeInTheDocument();
    expect(fetchMock.mock.calls.some(([url]) => pathOf(url).endsWith("/auth/login"))).toBe(false);
  });

  it("shows why signing in failed", async () => {
    mockApi({
      "GET /api/v1/session": problem(401, "UNAUTHORIZED"),
      "POST /api/v1/auth/login": problem(401, "INVALID_CREDENTIALS"),
    });
    renderApp("/sign-in");

    await signIn();

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "The email or password is not correct.",
    );
  });

  it("asks which business to open when there are several", async () => {
    let session = sessionIn(undefined);
    mockApi({
      "GET /api/v1/session": () => ({ body: session }),
      "PUT /api/v1/session/tenant": (body) => {
        expect(body).toEqual({ tenantId: xyz.id });
        session = sessionIn(xyz);
        return { body: session };
      },
    });
    renderApp("/");

    expect(await screen.findByRole("heading", { name: "Choose a business" })).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "XYZ Plumbing" }));

    expect(
      await screen.findByRole("heading", { name: /^Good (morning|afternoon|evening), Tom$/ }),
    ).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Switch business" })).toHaveTextContent(
      "XYZ Plumbing",
    );
  });

  it("explains when no business can be opened", async () => {
    mockApi({ "GET /api/v1/session": { body: sessionIn(undefined, []) } });
    renderApp("/");

    expect(await screen.findByText(/not active in any business/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Sign out" })).toBeInTheDocument();
  });
});

describe("working in a business", () => {
  it("switches to another business from the side menu", async () => {
    let session = sessionIn(abc);
    const fetchMock = mockApi({
      "GET /api/v1/session": () => ({ body: session }),
      "PUT /api/v1/session/tenant": () => {
        session = sessionIn(xyz);
        return { body: session };
      },
    });
    renderApp("/");

    await userEvent.click(await screen.findByRole("button", { name: "Switch business" }));
    await userEvent.click(await screen.findByRole("menuitem", { name: "XYZ Plumbing" }));

    await waitFor(() => {
      expect(screen.getByRole("button", { name: "Switch business" })).toHaveTextContent(
        "XYZ Plumbing",
      );
    });
    expect(fetchMock.mock.calls.some(([, init]) => init?.method === "PUT")).toBe(true);
  });

  it("goes back to sign-in when the session ended during a change", async () => {
    let sessionEnded = false;
    mockApi({
      "GET /api/v1/session": () =>
        sessionEnded ? problem(401, "UNAUTHORIZED") : { body: sessionIn(abc) },
      "PUT /api/v1/session/tenant": () => {
        sessionEnded = true;
        return problem(401, "UNAUTHORIZED");
      },
    });
    renderApp("/");

    await userEvent.click(await screen.findByRole("button", { name: "Switch business" }));
    await userEvent.click(await screen.findByRole("menuitem", { name: "XYZ Plumbing" }));

    expect(await screen.findByRole("heading", { name: "Sign in" })).toBeInTheDocument();
  });

  it("signs out and shows the sign-in page", async () => {
    let signedIn = true;
    mockApi({
      "GET /api/v1/session": () =>
        signedIn ? { body: sessionIn(abc) } : problem(401, "UNAUTHORIZED"),
      "POST /api/v1/auth/logout": () => {
        signedIn = false;
        return { status: 204 };
      },
    });
    renderApp("/");

    await userEvent.click(await screen.findByRole("button", { name: "Your account" }));
    await userEvent.click(await screen.findByRole("menuitem", { name: "Sign out" }));

    expect(await screen.findByRole("heading", { name: "Sign in" })).toBeInTheDocument();
  });
});
