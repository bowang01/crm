import { describe, expect, it } from "vitest";
import type { ActivityResponse, RecordConversationResponse } from "../api/generated/model";
import { categoryOf, countByCategory, emailThreads } from "./activityGroups";

const activity = (id: string, extra: Partial<ActivityResponse> = {}): ActivityResponse => ({
  id,
  type: "EMAIL",
  content: id,
  occurredAt: "2026-12-20T01:00:00Z",
  customerId: "c-1",
  canEdit: true,
  createdAt: "2026-12-20T01:00:00Z",
  version: 0,
  ...extra,
});

const conversation = (id: string, activityIds: string[]): RecordConversationResponse => ({
  id,
  outsideEmail: "aroha@example.com",
  lastMessageAt: "2026-12-20T01:00:00Z",
  activityIds,
});

describe("activity groups", () => {
  it("counts a meeting's result only under Meeting", () => {
    const visit = activity("a-1", { type: "VISIT", meetingId: "m-1" });
    expect(categoryOf(visit)).toBe("MEETING");
    expect(countByCategory([visit, activity("a-2", { type: "VISIT" }), activity("a-3")])).toEqual({
      EMAIL: 1,
      SMS: 0,
      CALL: 0,
      VISIT: 1,
      NOTE: 0,
      MEETING: 1,
    });
  });

  it("groups emails by conversation, the newest thread first, and keeps the rest apart", () => {
    // Newest first, as the list comes
    const emails = [activity("e-3"), activity("e-2"), activity("e-1"), activity("e-0")];
    const { threads, other } = emailThreads(emails, [
      conversation("k-old", ["e-1", "e-0-not-loaded"]),
      conversation("k-new", ["e-3", "e-2"]),
    ]);

    expect(threads.map((thread) => thread.conversation.id)).toEqual(["k-new", "k-old"]);
    expect(threads[0]?.activities.map((email) => email.id)).toEqual(["e-3", "e-2"]);
    expect(threads[1]?.activities.map((email) => email.id)).toEqual(["e-1"]);
    expect(other.map((email) => email.id)).toEqual(["e-0"]);
  });
});
