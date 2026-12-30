import type { ActivityResponse, RecordConversationResponse } from "../api/generated/model";

/** The tabs of a record's activity: its types, and Meeting for the result of a meeting, whatever its type. */
export const ACTIVITY_CATEGORIES = ["EMAIL", "SMS", "CALL", "VISIT", "NOTE", "MEETING"] as const;
export type ActivityCategory = (typeof ACTIVITY_CATEGORIES)[number];

/** A meeting's result counts only under Meeting, not again under its type (Visit or Call). */
export function categoryOf(activity: ActivityResponse): ActivityCategory {
  return activity.meetingId === undefined ? activity.type : "MEETING";
}

export function countByCategory(activities: ActivityResponse[]): Record<ActivityCategory, number> {
  const counts = Object.fromEntries(ACTIVITY_CATEGORIES.map((category) => [category, 0])) as Record<
    ActivityCategory,
    number
  >;
  for (const activity of activities) {
    counts[categoryOf(activity)] += 1;
  }
  return counts;
}

export interface EmailThread {
  conversation: RecordConversationResponse;
  /** Newest first, as the activities came. */
  activities: ActivityResponse[];
}

/**
 * The email activities by the conversation they were filed from, the thread with the newest email first; emails of
 * no known conversation (written by hand, or older than the conversations) are left in other.
 */
export function emailThreads(
  emails: ActivityResponse[],
  conversations: RecordConversationResponse[],
): { threads: EmailThread[]; other: ActivityResponse[] } {
  const conversationOf = new Map<string, RecordConversationResponse>();
  for (const conversation of conversations) {
    for (const activityId of conversation.activityIds) {
      conversationOf.set(activityId, conversation);
    }
  }
  const threads = new Map<string, EmailThread>();
  const other: ActivityResponse[] = [];
  for (const email of emails) {
    const conversation = conversationOf.get(email.id);
    if (conversation === undefined) {
      other.push(email);
      continue;
    }
    const thread = threads.get(conversation.id);
    if (thread === undefined) {
      threads.set(conversation.id, { conversation, activities: [email] });
    } else {
      thread.activities.push(email);
    }
  }
  // A Map keeps the order of first insertion: the thread of the newest email comes first
  return { threads: [...threads.values()], other };
}
