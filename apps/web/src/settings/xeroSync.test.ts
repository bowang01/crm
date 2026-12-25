import { describe, expect, it } from "vitest";
import { syncProblem } from "./xeroSync";

describe("syncProblem", () => {
  it("asks to connect again when the token or the connection was refused", () => {
    expect(syncProblem("AUTH")).toBe("RECONNECT");
    expect(syncProblem("RECONNECT_NEEDED")).toBe("RECONNECT");
  });

  it("names a rate limit and an outage apart", () => {
    expect(syncProblem("RATE_LIMITED")).toBe("RATE_LIMITED");
    expect(syncProblem("UNAVAILABLE")).toBe("UNAVAILABLE");
  });

  it("reads a refused request and any unknown code as Xero refusing", () => {
    expect(syncProblem("REJECTED")).toBe("REFUSED");
    expect(syncProblem("SOMETHING_NEW")).toBe("REFUSED");
  });
});
