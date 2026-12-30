/** Small helpers for the HTML of the email editor (docs/adr/0018). The server cleans the HTML again. */

const ESCAPES: Record<string, string> = {
  "&": "&amp;",
  "<": "&lt;",
  ">": "&gt;",
  '"': "&quot;",
  "'": "&#39;",
};

/** Whether the HTML has nothing to send: no picture and no text other than spaces. */
export function isBlankHtml(html: string): boolean {
  if (/<img\b/i.test(html)) return false;
  const text = html
    .replace(/<[^>]*>/g, "")
    .replace(/&nbsp;|&#160;/g, " ")
    .trim();
  return text === "";
}

/** Plain text as editor HTML: a paragraph per blank-line block, line breaks as <br>. */
export function textToHtml(text: string): string {
  const trimmed = text.trim();
  if (trimmed === "") return "";
  return trimmed
    .split(/\n\s*\n/)
    .map(
      (block) =>
        `<p>${block
          .replace(/[&<>"']/g, (c) => ESCAPES[c] ?? c)
          .split("\n")
          .join("<br>")}</p>`,
    )
    .join("");
}

/** The body with the member's signature after an empty line, ready for the editor. */
export function withSignature(body: string, signature: string | undefined): string {
  const start = body === "" ? "<p></p>" : body;
  return signature === undefined || isBlankHtml(signature) ? start : `${start}<p></p>${signature}`;
}
