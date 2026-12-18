import { describe, expect, it } from "vitest";
import { ApiError } from "../api/http";
import { createQueryClient } from "./queryClient";

function retry(failureCount: number, error: Error): boolean {
  const option = createQueryClient().getDefaultOptions().queries?.retry;
  if (typeof option !== "function") {
    throw new Error("retry should be a function");
  }
  return option(failureCount, error);
}

describe("query retries", () => {
  it("does not retry client errors such as 401 or 404", () => {
    expect(retry(0, new ApiError(401, { code: "UNAUTHORIZED" }))).toBe(false);
    expect(retry(0, new ApiError(404, { code: "NOT_FOUND" }))).toBe(false);
  });

  it("retries server and network errors twice", () => {
    expect(retry(0, new ApiError(503, {}))).toBe(true);
    expect(retry(1, new TypeError("Failed to fetch"))).toBe(true);
    expect(retry(2, new TypeError("Failed to fetch"))).toBe(false);
  });
});
