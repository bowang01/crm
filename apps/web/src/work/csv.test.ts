import { describe, expect, it } from "vitest";
import { toCsv } from "./csv";

describe("toCsv", () => {
  it("quotes every cell, so commas, quotes and line breaks stay in it", () => {
    expect(
      toCsv([
        ["When", "What"],
        ["1/12/2026", 'Said "yes",\nthen left'],
      ]),
    ).toBe('\ufeff"When","What"\r\n"1/12/2026","Said ""yes"",\nthen left"');
  });

  it("stops text from running as a formula in a spreadsheet", () => {
    expect(toCsv([["=1+1", "+64 21 555 010", "plain"]])).toBe(
      `\ufeff"'=1+1","'+64 21 555 010","plain"`,
    );
  });
});
