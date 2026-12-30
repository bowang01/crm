import type { ThreadAttachment } from "../api/generated/model";

/** Pictures loaded from the sender's server: they tell the sender the mail was opened (docs/adr/0019). */
export function hasRemoteImages(html: string): boolean {
  return /<img\b[^>]*\bsrc\s*=\s*["']?\s*https?:/i.test(html);
}

/** Where the mail's own pictures are served; nothing else of the CRM may be loaded by a mail. */
const PART_PATH = "/api/v1/inbox/attachments/";

/**
 * The mail without pictures that point at the CRM itself, other than its own parts: such a picture would be a
 * request with the reader's session to a page the sender chose.
 */
export function withoutOwnPages(html: string, origin: string): string {
  const document = new DOMParser().parseFromString(html, "text/html");
  for (const image of Array.from(document.querySelectorAll("img"))) {
    const url = new URL(image.getAttribute("src") ?? "", origin);
    if (url.origin === origin && !url.pathname.startsWith(PART_PATH)) {
      image.remove();
    }
  }
  return document.body.innerHTML;
}

/**
 * The page shown in the mail's sandboxed frame. The server cleaned the HTML already; the policy is a second
 * wall: no scripts, no forms, no fonts or frames, pictures only from the CRM itself unless the reader allows
 * the sender's. Links open in a new tab.
 */
export function frameDocument(html: string, showRemote: boolean, origin: string): string {
  const own = `${origin}${PART_PATH}`;
  const images = showRemote ? `${own} data: https:` : `${own} data:`;
  const policy = `default-src 'none'; style-src 'unsafe-inline'; img-src ${images}; form-action 'none'`;
  return (
    "<!DOCTYPE html><html><head>" +
    `<meta http-equiv="Content-Security-Policy" content="${policy}">` +
    '<meta charset="utf-8"><meta name="referrer" content="no-referrer"><base target="_blank">' +
    "<style>html,body{margin:0;padding:0;background:transparent}" +
    "body{display:flow-root;font:14px/1.5 Inter,system-ui,sans-serif;color:#1f2330;overflow-wrap:anywhere}" +
    "img{max-width:100%;height:auto}table{max-width:100%}blockquote{margin:0 0 0 8px;padding-left:8px;" +
    "border-left:2px solid #d0d4de;color:#5c6170}</style>" +
    `</head><body>${withoutOwnPages(html, origin)}</body></html>`
  );
}

/** Where a file of the thread is read: received files from the inbox, sent ones from the message. */
export function attachmentUrl(attachment: ThreadAttachment, inline: boolean): string {
  const base =
    attachment.kind === "RECEIVED"
      ? `/api/v1/inbox/attachments/${attachment.id}/content`
      : `/api/v1/messages/attachments/${attachment.id}/content`;
  return inline ? `${base}?inline=true` : base;
}
