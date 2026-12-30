import { describe, expect, it } from "vitest";
import { isBlankHtml, textToHtml, withSignature } from "./emailHtml";

describe("isBlankHtml", () => {
  it("is blank without text or pictures", () => {
    expect(isBlankHtml("<p></p><p>&nbsp; </p>")).toBe(true);
    expect(isBlankHtml("<p>Hi</p>")).toBe(false);
    expect(isBlankHtml('<p><img src="/api/v1/me/signature/images/1"></p>')).toBe(false);
  });
});

describe("textToHtml", () => {
  it("escapes the text and keeps its paragraphs and line breaks", () => {
    expect(textToHtml("Kia ora <Kim>\nThanks\n\nAroha & co")).toBe(
      "<p>Kia ora &lt;Kim&gt;<br>Thanks</p><p>Aroha &amp; co</p>",
    );
    expect(textToHtml("  ")).toBe("");
  });
});

describe("withSignature", () => {
  it("puts the signature after an empty line, or leaves the body alone without one", () => {
    expect(withSignature("<p>Hi</p>", "<p>Aroha</p>")).toBe("<p>Hi</p><p></p><p>Aroha</p>");
    expect(withSignature("", "<p>Aroha</p>")).toBe("<p></p><p></p><p>Aroha</p>");
    expect(withSignature("<p>Hi</p>", undefined)).toBe("<p>Hi</p>");
  });
});
