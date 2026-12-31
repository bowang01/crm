import { describe, expect, it } from "vitest";
import { splitHtml, splitText } from "./mailQuote";

describe("splitHtml", () => {
  it("folds away what follows the server's mark", () => {
    const split = splitHtml(
      "<div>Thanks!</div><div data-crm-quote><div>On Mon, Kim wrote:</div><blockquote>Earlier</blockquote></div>",
    );
    expect(split.reply).toBe("<div>Thanks!</div>");
    expect(split.quoted).toContain("Earlier");
  });

  it("finds an Outlook header after a line in mail stored before the mark", () => {
    const split = splitHtml(
      "<div>hahahahahah</div><hr><div><b>发件人:</b> Olivia Reid<br><b>主题:</b> Re: quote</div><div>that sounds good</div>",
    );
    expect(split.reply).toBe("<div>hahahahahah</div>");
    expect(split.quoted).toContain("that sounds good");
  });

  it("keeps the ancestors of the quote whole on both sides", () => {
    const split = splitHtml('<div><p>New</p><p data-crm-quote="">Old</p></div>');
    expect(split.reply).toBe("<div><p>New</p></div>");
    expect(split.quoted).toBe('<div><p data-crm-quote="">Old</p></div>');
  });

  it("leaves a mail that is all quote, or has none, as it is", () => {
    expect(splitHtml("<div data-crm-quote>Old</div>")).toEqual({
      reply: "<div data-crm-quote>Old</div>",
      quoted: "",
    });
    expect(splitHtml("<p>Hello</p>").quoted).toBe("");
  });
});

describe("splitText", () => {
  it("folds away the quoted lines of a plain text reply", () => {
    expect(splitText("Sounds good\n\nOn Mon, 30 Dec 2026, Kim <k@x.nz> wrote:\n> Earlier")).toEqual(
      {
        reply: "Sounds good",
        quoted: "On Mon, 30 Dec 2026, Kim <k@x.nz> wrote:\n> Earlier",
      },
    );
    expect(splitText("Yes\n\nFrom: Olivia\nSent: today").reply).toBe("Yes");
  });

  it("keeps a text without a quote, or one that starts with it", () => {
    expect(splitText("Hello\nFrom: me").quoted).toBe("");
    expect(splitText("> only quote").quoted).toBe("");
  });
});
