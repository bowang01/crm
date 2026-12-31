import { describe, expect, it } from "vitest";
import { readMetaCallback } from "./metaConnection";

describe("readMetaCallback", () => {
  it("completes with the code and state Facebook sent back", () => {
    expect(readMetaCallback(new URLSearchParams("code=abc&state=xyz"))).toEqual({
      kind: "complete",
      code: "abc",
      state: "xyz",
    });
  });

  it("fails when the admin cancelled, even with a state", () => {
    expect(
      readMetaCallback(
        new URLSearchParams("error=access_denied&error_reason=user_denied&state=xyz"),
      ),
    ).toEqual({ kind: "failed" });
  });

  it("fails without a code or a state", () => {
    expect(readMetaCallback(new URLSearchParams("state=xyz"))).toEqual({ kind: "failed" });
    expect(readMetaCallback(new URLSearchParams("code=abc&state=%20"))).toEqual({ kind: "failed" });
  });
});
