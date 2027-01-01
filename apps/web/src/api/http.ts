/**
 * The fetch function every generated API call goes through (see orval.config.ts).
 * - Sends the session cookie (same origin) and, for changing requests, the CSRF token that
 *   Spring Security's csrf.spa() puts in the XSRF-TOKEN cookie.
 * - Turns error responses (RFC 9457 Problem Details with our `code`) into an ApiError.
 */

const CSRF_COOKIE = "XSRF-TOKEN";
const CSRF_HEADER = "X-XSRF-TOKEN";
const SAFE_METHODS = new Set(["GET", "HEAD", "OPTIONS"]);

/** Codes from docs/api-conventions.md. Each one has a text under errors.<CODE> in the i18n resources. */
export const API_ERROR_CODES = [
  "VALIDATION_FAILED",
  "UNAUTHORIZED",
  "INVALID_CREDENTIALS",
  "FORBIDDEN",
  "TENANT_REQUIRED",
  "NOT_FOUND",
  "CONFLICT",
  "CONCURRENCY_CONFLICT",
  "DUPLICATE_EMAIL",
  "CUSTOMER_HAS_OPEN_WORK",
  "LEAD_CLOSED",
  "LEAD_WON",
  "QUOTE_REQUIRED",
  "CAMPAIGN_CONTENT_REQUIRED",
  "CAMPAIGN_CONTACT_REQUIRED",
  "CAMPAIGN_SENDER_UNAVAILABLE",
  "CAMPAIGN_SEND_IN_PROGRESS",
  "NAME_TAKEN",
  "IN_USE",
  "ONLY_ADMIN",
  "CANNOT_DEACTIVATE_SELF",
  "ALREADY_MEMBER",
  "TOO_MANY_REQUESTS",
  "FILE_TOO_LARGE",
  "FILE_TYPE_NOT_ALLOWED",
  "INTEGRATION_NOT_CONFIGURED",
  "XERO_NOT_CONNECTED",
  "XERO_RECONNECT_NEEDED",
  "XERO_REFUSED",
  "XERO_UNAVAILABLE",
  "INVOICE_CHANGED",
  "INVOICE_BUSY",
  "INVOICE_HAS_PAYMENTS",
  "INVOICE_GST_DETAILS",
  "INVOICE_BUYER_DETAILS",
  "INVOICE_SOURCE_CHANGED",
  "MAILBOX_SIGN_IN_FAILED",
  "MAILBOX_NEEDS_RECONNECT",
  "SETUP_LINK_INVALID",
  "RESET_LINK_INVALID",
  "INTERNAL_ERROR",
] as const;

export type ApiErrorCode = (typeof API_ERROR_CODES)[number];

interface ProblemDetail {
  status?: number;
  title?: string;
  detail?: string;
  code?: string;
  errors?: unknown;
}

export class ApiError extends Error {
  readonly status: number;
  /** One of API_ERROR_CODES, or undefined when the response carried no known code. */
  readonly code: ApiErrorCode | undefined;
  /** Field messages of VALIDATION_FAILED, as the backend sent them. */
  readonly errors: unknown;
  /** The detail the backend sent; for some codes a short code of its own (e.g. MAILBOX_SIGN_IN_FAILED). */
  readonly detail: string | undefined;

  constructor(status: number, problem: ProblemDetail) {
    super(problem.detail ?? problem.title ?? `HTTP ${status}`);
    this.name = "ApiError";
    this.status = status;
    this.code = isApiErrorCode(problem.code) ? problem.code : undefined;
    this.errors = problem.errors;
    this.detail = problem.detail;
  }
}

function isApiErrorCode(value: unknown): value is ApiErrorCode {
  return typeof value === "string" && (API_ERROR_CODES as readonly string[]).includes(value);
}

/** The i18n key of the message to show for any error thrown by an API call. */
export type ApiErrorKey = `errors.${ApiErrorCode | "UNKNOWN"}`;

export function apiErrorKey(error: unknown): ApiErrorKey {
  if (error instanceof ApiError && error.code) {
    return `errors.${error.code}`;
  }
  return "errors.UNKNOWN";
}

function readCookie(name: string): string | undefined {
  const prefix = `${name}=`;
  const cookie = document.cookie.split("; ").find((c) => c.startsWith(prefix));
  return cookie === undefined ? undefined : decodeURIComponent(cookie.slice(prefix.length));
}

async function readProblem(response: Response): Promise<ProblemDetail> {
  const type = response.headers.get("Content-Type") ?? "";
  if (type.includes("json")) {
    try {
      return (await response.json()) as ProblemDetail;
    } catch {
      return {};
    }
  }
  return {};
}

export async function apiFetch<T>(url: string, options: RequestInit = {}): Promise<T> {
  const headers = new Headers(options.headers);
  if (!headers.has("Accept")) {
    headers.set("Accept", "application/json, application/problem+json");
  }

  const method = (options.method ?? "GET").toUpperCase();
  if (!SAFE_METHODS.has(method)) {
    const token = readCookie(CSRF_COOKIE);
    if (token !== undefined) {
      headers.set(CSRF_HEADER, token);
    }
  }

  const response = await fetch(url, { ...options, headers, credentials: "same-origin" });

  if (!response.ok) {
    throw new ApiError(response.status, await readProblem(response));
  }

  return (await readBody(response)) as T;
}

/** JSON bodies are parsed; files such as exports come back as a Blob; empty bodies as undefined. */
async function readBody(response: Response): Promise<unknown> {
  const type = response.headers.get("Content-Type") ?? "";
  if (type === "" || type.includes("json")) {
    const text = await response.text();
    return text === "" ? undefined : (JSON.parse(text) as unknown);
  }
  return response.blob();
}
