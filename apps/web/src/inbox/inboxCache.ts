import type { QueryClient } from "@tanstack/react-query";
import {
  getGetInboxMessageQueryKey,
  getGetInboxSummaryQueryKey,
  getListInboxMessagesQueryKey,
} from "../api/generated/endpoints/inbox-controller/inbox-controller";

/** After a message is read, saved or deleted, the list, the open message and the unread count are read again. */
export function refreshInbox(queryClient: QueryClient): Promise<void> {
  const prefixes = [
    getListInboxMessagesQueryKey()[0],
    getGetInboxSummaryQueryKey()[0],
    getGetInboxMessageQueryKey("")[0],
  ];
  return queryClient.invalidateQueries({
    predicate: (query) => {
      const [first] = query.queryKey;
      return typeof first === "string" && prefixes.some((prefix) => first.startsWith(prefix));
    },
  });
}
