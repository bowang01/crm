import { afterEach, describe, expect, it, vi } from "vitest";
import { en } from "../i18n/en";
import { API_ERROR_CODES, ApiError, apiErrorKey, apiFetch } from "./http";

function mockFetch(response: Response) {
  const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(response);
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

function sentHeaders(fetchMock: ReturnType<typeof mockFetch>): Headers {
  const init = fetchMock.mock.calls[0]?.[1];
  return new Headers(init?.headers);
}

afterEach(() => {
  vi.unstubAllGlobals();
  document.cookie = "XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT";
});

describe("apiFetch", () => {
  it("returns the parsed JSON body", async () => {
    mockFetch(Response.json({ id: "1" }));

    await expect(apiFetch<{ id: string }>("/api/v1/things/1")).resolves.toEqual({ id: "1" });
  });

  it("returns undefined for an empty body", async () => {
    mockFetch(new Response(null, { status: 204 }));

    await expect(apiFetch("/api/v1/things/1", { method: "DELETE" })).resolves.toBeUndefined();
  });

  it("sends the CSRF cookie back as a header on changing requests only", async () => {
    document.cookie = "XSRF-TOKEN=abc%3D123";

    const post = mockFetch(Response.json({}));
    await apiFetch("/api/v1/things", { method: "POST" });
    expect(sentHeaders(post).get("X-XSRF-TOKEN")).toBe("abc=123");

    const get = mockFetch(Response.json({}));
    await apiFetch("/api/v1/things");
    expect(sentHeaders(get).get("X-XSRF-TOKEN")).toBeNull();
  });

  it("turns Problem Details into an ApiError with the error code", async () => {
    mockFetch(
      Response.json(
        { status: 409, title: "Conflict", code: "LEAD_CLOSED" },
        { status: 409, headers: { "Content-Type": "application/problem+json" } },
      ),
    );

    const error = await apiFetch("/api/v1/leads/1", { method: "PUT" }).catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 409, code: "LEAD_CLOSED" });
    expect(apiErrorKey(error)).toBe("errors.LEAD_CLOSED");
  });

  it("falls back to the unknown error text for responses without a known code", async () => {
    mockFetch(new Response("Bad gateway", { status: 502 }));

    const error = await apiFetch("/api/v1/things").catch((e: unknown) => e);

    expect(error).toMatchObject({ status: 502, code: undefined });
    expect(apiErrorKey(error)).toBe("errors.UNKNOWN");
    expect(apiErrorKey(new TypeError("Failed to fetch"))).toBe("errors.UNKNOWN");
  });
});

describe("error texts", () => {
  it("has an English text for every error code", () => {
    for (const code of API_ERROR_CODES) {
      expect(en.errors[code]).toBeTruthy();
    }
  });
});

describe("apiFetch edge cases", () => {
  it("sends no CSRF header on HEAD or OPTIONS, nor when the cookie is not set yet", async () => {
    document.cookie = "XSRF-TOKEN=abc";
    const head = mockFetch(new Response(null, { status: 200 }));
    await apiFetch("/api/v1/things", { method: "HEAD" });
    expect(sentHeaders(head).get("X-XSRF-TOKEN")).toBeNull();

    document.cookie = "XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT";
    const post = mockFetch(Response.json({}));
    await apiFetch("/api/v1/things", { method: "POST" });
    expect(sentHeaders(post).get("X-XSRF-TOKEN")).toBeNull();
  });

  it("finds the CSRF cookie among other cookies", async () => {
    document.cookie = "theme=dark";
    document.cookie = "XSRF-TOKEN=a=b";
    const post = mockFetch(Response.json({}));

    await apiFetch("/api/v1/things", { method: "PATCH" });

    expect(sentHeaders(post).get("X-XSRF-TOKEN")).toBe("a=b");
    document.cookie = "theme=; expires=Thu, 01 Jan 1970 00:00:00 GMT";
  });

  it("keeps an Accept header the caller set and returns non-JSON bodies as a Blob", async () => {
    const fetchMock = mockFetch(new Response("a,b", { headers: { "Content-Type": "text/csv" } }));

    const body = await apiFetch<Blob>("/api/v1/export", { headers: { Accept: "text/csv" } });

    expect(sentHeaders(fetchMock).get("Accept")).toBe("text/csv");
    expect(body).toBeInstanceOf(Blob);
  });

  it("still throws an ApiError when an error body is not valid JSON", async () => {
    mockFetch(
      new Response("{oops", { status: 500, headers: { "Content-Type": "application/json" } }),
    );

    const error = await apiFetch("/api/v1/things").catch((e: unknown) => e);

    expect(error).toMatchObject({ status: 500, code: undefined });
  });
});
