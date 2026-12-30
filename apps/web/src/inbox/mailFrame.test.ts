import { describe, expect, it } from "vitest";
import { attachmentUrl, frameDocument, hasRemoteImages, withoutOwnPages } from "./mailFrame";

const ORIGIN = "https://crm.example";

describe("hasRemoteImages", () => {
  it("finds pictures from outside, not the CRM's own", () => {
    expect(hasRemoteImages('<p><img alt="x" src="https://t.example/p.gif"></p>')).toBe(true);
    expect(hasRemoteImages('<img src="/api/v1/inbox/attachments/1/content?inline=true">')).toBe(
      false,
    );
    expect(hasRemoteImages('<a href="https://kim.example">site</a>')).toBe(false);
  });
});

describe("frameDocument", () => {
  it("blocks outside pictures until they are allowed", () => {
    expect(frameDocument("<p>Hi</p>", false, ORIGIN)).toContain(
      "img-src https://crm.example/api/v1/inbox/attachments/ data:;",
    );
    expect(frameDocument("<p>Hi</p>", true, ORIGIN)).toContain(
      "img-src https://crm.example/api/v1/inbox/attachments/ data: https:;",
    );
  });

  it("allows no scripts or forms and opens links in a new tab", () => {
    const page = frameDocument("<p>Hi</p>", true, ORIGIN);
    expect(page).toContain("default-src 'none'");
    expect(page).toContain("form-action 'none'");
    expect(page).toContain('<base target="_blank">');
    expect(page).toContain("<body><p>Hi</p></body>");
    expect(page).toContain('content="no-referrer"');
  });
});

describe("withoutOwnPages", () => {
  it("keeps the mail's own parts and outside pictures, drops other pages of the CRM", () => {
    const html = withoutOwnPages(
      '<img src="/api/v1/inbox/attachments/a1/content?inline=true">' +
        '<img src="https://crm.example/api/v1/me">' +
        '<img src="/logout">' +
        '<img src="https://cdn.example/logo.png">',
      ORIGIN,
    );
    expect(html).toContain("/api/v1/inbox/attachments/a1/content");
    expect(html).toContain("https://cdn.example/logo.png");
    expect(html).not.toContain("/api/v1/me");
    expect(html).not.toContain("/logout");
  });
});

describe("attachmentUrl", () => {
  const file = {
    id: "f1",
    fileName: "a.pdf",
    contentType: "application/pdf",
    sizeBytes: 1,
    previewable: true,
  };

  it("reads received files from the inbox and sent ones from the message", () => {
    expect(attachmentUrl({ ...file, kind: "RECEIVED" }, false)).toBe(
      "/api/v1/inbox/attachments/f1/content",
    );
    expect(attachmentUrl({ ...file, kind: "SENT" }, true)).toBe(
      "/api/v1/messages/attachments/f1/content?inline=true",
    );
  });
});
