/**
 * A reply carries the mail it answers. The thread shows only what is new and folds the quoted mail away,
 * as mail programs do; the server stores the whole mail.
 */
export interface Split {
  reply: string;
  /** Empty when nothing was found, or when nothing but the quote would be left. */
  quoted: string;
}

/** The mark the server sets where a mail program put the quoted mail (EmailHtml.QUOTE_MARK). */
const QUOTE_MARK = "data-crm-quote";

/** Header lines a quoted mail starts with, in the languages the senders write: From:, 发件人:, Von:, De: */
const HEADER = /^\s*(from|发件人|寄件者|von|de)\s*[:：]/i;
/** "On Mon, 30 Dec 2026, Kim wrote:" and its Chinese form. */
const WROTE = /^\s*(on\b.{4,300}\bwrote|.{4,300}写道)\s*[:：]?\s*$/is;
const ORIGINAL = /^\s*-{2,}\s*(original message|forwarded message|原始邮件|转发的邮件)/i;

function textOf(element: Element | null): string {
  return (element?.textContent ?? "").replace(/\s+/g, " ").trim();
}

/** Where the quote begins in received HTML: the server's mark, else the shapes of mail stored before it. */
function quoteStart(body: HTMLElement): Element | null {
  const marked = body.querySelector(`[${QUOTE_MARK}]`);
  if (marked !== null) return marked;
  for (const element of Array.from(body.querySelectorAll("hr, div, p, blockquote"))) {
    if (element.tagName === "HR" && HEADER.test(textOf(element.nextElementSibling))) {
      return element;
    }
    if (element.tagName === "BLOCKQUOTE" && WROTE.test(textOf(element.previousElementSibling))) {
      return element.previousElementSibling;
    }
    if (element.tagName !== "BLOCKQUOTE" && ORIGINAL.test(textOf(element))) {
      return element;
    }
  }
  return null;
}

/**
 * The element and everything after it in the mail, taken out of the document. A range keeps the ancestors
 * of the start (a table, a wrapping div) whole on both sides.
 */
function cutFrom(start: Element, body: HTMLElement): string {
  const range = body.ownerDocument.createRange();
  range.setStartBefore(start);
  range.setEnd(body, body.childNodes.length);
  const holder = body.ownerDocument.createElement("div");
  holder.appendChild(range.extractContents());
  return holder.innerHTML;
}

export function splitHtml(html: string): Split {
  const document = new DOMParser().parseFromString(html, "text/html");
  const start = quoteStart(document.body);
  if (start === null) return { reply: html, quoted: "" };
  const quoted = cutFrom(start, document.body);
  if (textOf(document.body) === "" && document.body.querySelector("img") === null) {
    return { reply: html, quoted: "" };
  }
  return { reply: document.body.innerHTML, quoted };
}

/** The same for plain text: the quote begins at a header line, an "… wrote:" line or the first "> " line. */
export function splitText(text: string): Split {
  const lines = text.split("\n");
  const start = lines.findIndex(
    (line, index) =>
      ORIGINAL.test(line) ||
      WROTE.test(line) ||
      /^_{5,}\s*$/.test(line) ||
      line.startsWith(">") ||
      (HEADER.test(line) && index > 0 && lines[index - 1]?.trim() === ""),
  );
  if (start <= 0) return { reply: text, quoted: "" };
  const reply = lines.slice(0, start).join("\n").trimEnd();
  if (reply.trim() === "") return { reply: text, quoted: "" };
  return { reply, quoted: lines.slice(start).join("\n") };
}
