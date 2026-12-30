/** One event of the live inbox stream, GET /api/v1/inbox/events (docs/adr/0018). */
export type InboxEvent = { type: "MESSAGE"; conversationId: string } | { type: "CHANGED" };

/** Reads the data of one stream event; anything else than a known event gives undefined. */
export function parseInboxEvent(data: unknown): InboxEvent | undefined {
  if (typeof data !== "string") return undefined;
  let value: unknown;
  try {
    value = JSON.parse(data);
  } catch {
    return undefined;
  }
  if (typeof value !== "object" || value === null) return undefined;
  const { type, conversationId } = value as Record<string, unknown>;
  if (type === "CHANGED") return { type };
  if (type === "MESSAGE" && typeof conversationId === "string" && conversationId !== "") {
    return { type, conversationId };
  }
  return undefined;
}

/** The browser tab title: the unread count in front of the app name, as mail apps do. */
export function tabTitle(appName: string, unread: number | undefined): string {
  return unread !== undefined && unread > 0
    ? `(${unread > 99 ? "99+" : String(unread)}) ${appName}`
    : appName;
}
