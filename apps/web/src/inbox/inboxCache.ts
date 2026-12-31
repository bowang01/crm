import type { QueryClient } from "@tanstack/react-query";
import {
  getGetConversationQueryKey,
  getGetInboxSummaryQueryKey,
  getListConversationsQueryKey,
} from "../api/generated/endpoints/inbox-controller/inbox-controller";

/**
 * After a conversation is read, linked, answered or deleted, the lists, the open thread and the unread count are
 * read again.
 */
export function refreshInbox(queryClient: QueryClient): Promise<void> {
  const prefixes = [
    getListConversationsQueryKey()[0],
    getGetInboxSummaryQueryKey()[0],
    getGetConversationQueryKey("")[0],
  ];
  return queryClient.invalidateQueries({
    predicate: (query) => {
      const [first] = query.queryKey;
      return typeof first === "string" && prefixes.some((prefix) => first.startsWith(prefix));
    },
  });
}
