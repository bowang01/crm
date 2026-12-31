import { describe, expect, it } from "vitest";
import { parseInboxEvent, tabTitle } from "./inboxEvents";

describe("parseInboxEvent", () => {
  it("reads a new message with its conversation", () => {
    expect(parseInboxEvent('{"type":"MESSAGE","conversationId":"c1"}')).toEqual({
      type: "MESSAGE",
      conversationId: "c1",
    });
  });

  it("reads a change", () => {
    expect(parseInboxEvent('{"type":"CHANGED"}')).toEqual({ type: "CHANGED" });
  });

  it("ignores broken or unknown data", () => {
    expect(parseInboxEvent("not json")).toBeUndefined();
    expect(parseInboxEvent('{"type":"MESSAGE"}')).toBeUndefined();
    expect(parseInboxEvent('{"type":"OTHER"}')).toBeUndefined();
    expect(parseInboxEvent("null")).toBeUndefined();
    expect(parseInboxEvent(undefined)).toBeUndefined();
  });
});

describe("tabTitle", () => {
  it("shows the unread count in front of the name", () => {
    expect(tabTitle("CRM", 3)).toBe("(3) CRM");
    expect(tabTitle("CRM", 120)).toBe("(99+) CRM");
  });

  it("shows only the name when nothing is unread", () => {
    expect(tabTitle("CRM", 0)).toBe("CRM");
    expect(tabTitle("CRM", undefined)).toBe("CRM");
  });
});
