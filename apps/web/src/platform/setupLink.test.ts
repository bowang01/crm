import { describe, expect, it } from "vitest";
import { passwordFits, readSetupToken, setupLinkUrl } from "./setupLink";

describe("set-up link", () => {
  it("keeps the token after the hash, out of the path", () => {
    expect(setupLinkUrl("https://crm.example.com", "abc-_1")).toBe(
      "https://crm.example.com/account-setup#abc-_1",
    );
  });

  it("checks the password as the server does", () => {
    expect(passwordFits("eleven-char")).toBe(false);
    expect(passwordFits("twelve-chars")).toBe(true);
    expect(passwordFits(" ".repeat(12))).toBe(false);
    // 3 bytes each: 75 bytes is past what bcrypt reads
    expect(passwordFits("密".repeat(25))).toBe(false);
    expect(passwordFits("密".repeat(24))).toBe(true);
  });

  it("reads the token back and treats an empty hash as no link", () => {
    expect(readSetupToken("#abc-_1")).toBe("abc-_1");
    expect(readSetupToken("")).toBeUndefined();
    expect(readSetupToken("#")).toBeUndefined();
  });
});
