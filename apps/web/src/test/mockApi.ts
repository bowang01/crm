import { vi } from "vitest";
import type { SessionResponse } from "../api/generated/model";

export interface MockResponse {
  status?: number;
  body?: unknown;
}

type Handler = MockResponse | ((body: unknown) => MockResponse);

/**
 * Replaces fetch with fixed answers per "METHOD /path?query" or "METHOD /path". Unknown requests
 * fail the test with a 404.
 * Returns the mock, so tests can check which requests were sent.
 */
export function mockApi(handlers: Record<string, Handler>) {
  const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
    const path = pathOf(input);
    const method = (init?.method ?? "GET").toUpperCase();
    const handler =
      handlers[`${method} ${path}${searchOf(input)}`] ?? handlers[`${method} ${path}`];
    const body = bodyOf(init);
    const answer =
      handler === undefined
        ? { status: 404 }
        : typeof handler === "function"
          ? handler(body)
          : handler;
    const status = answer.status ?? 200;
    const isError = status >= 400;
    return Promise.resolve(
      new Response(answer.body === undefined ? null : JSON.stringify(answer.body), {
        status,
        headers:
          answer.body === undefined
            ? {}
            : { "Content-Type": isError ? "application/problem+json" : "application/json" },
      }),
    );
  });
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

/** The path of a request that fetch received. */
export function pathOf(input: RequestInfo | URL): string {
  const url = typeof input === "string" ? input : input instanceof URL ? input.href : input.url;
  return new URL(url, "http://localhost").pathname;
}

/** The query string of a request that fetch received, with its ?, or an empty string. */
export function searchOf(input: RequestInfo | URL): string {
  const url = typeof input === "string" ? input : input instanceof URL ? input.href : input.url;
  return new URL(url, "http://localhost").search;
}

/** The JSON body of a request that fetch received. */
export function bodyOf(init: RequestInit | undefined): unknown {
  return typeof init?.body === "string" ? JSON.parse(init.body) : undefined;
}

export const problem = (status: number, code: string): MockResponse => ({
  status,
  body: { status, code },
});

export const tom = { id: "u-1", displayName: "Tom Baker", email: "tom@example.com" };
export const abc = { id: "t-abc", name: "ABC Builders" };
export const xyz = { id: "t-xyz", name: "XYZ Plumbing" };

export function sessionIn(
  tenant: { id: string; name: string } | undefined,
  tenants = [abc, xyz],
): SessionResponse {
  return {
    user: { ...tom, platformAdmin: false },
    tenants,
    currentTenant:
      tenant === undefined
        ? undefined
        : {
            ...tenant,
            timeZone: "Pacific/Auckland",
            currency: "NZD",
            locale: "en-NZ",
            acceptingWork: true,
            role: {
              id: "r-1",
              name: "Sales rep",
              admin: false,
              scope: "OWN",
              createScope: "OWN",
              handOverScope: "TEAM",
              canUsePool: true,
              canUseCampaigns: true,
              canUseInbox: true,
              canCreateInvoices: false,
              canRecordPayments: false,
              canCorrectStage: false,
              canDelete: true,
              canManageSettings: false,
              canManageMembers: false,
            },
          },
  };
}
