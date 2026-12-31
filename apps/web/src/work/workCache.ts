import type { QueryClient } from "@tanstack/react-query";
import { getListActivitiesQueryKey } from "../api/generated/endpoints/activity-controller/activity-controller";
import { getListSentMessagesQueryKey } from "../api/generated/endpoints/sent-message-controller/sent-message-controller";
import { getListMeetingsQueryKey } from "../api/generated/endpoints/meeting-controller/meeting-controller";
import { getListTasksQueryKey } from "../api/generated/endpoints/task-controller/task-controller";

/** After an activity, task or meeting changes, every list of them (a record's and My tasks) is read again. */
export function refreshWork(queryClient: QueryClient): Promise<void> {
  const prefixes = [
    getListActivitiesQueryKey()[0],
    getListTasksQueryKey()[0],
    getListMeetingsQueryKey()[0],
    getListSentMessagesQueryKey()[0],
  ];
  return queryClient.invalidateQueries({
    predicate: (query) => {
      const [first] = query.queryKey;
      return typeof first === "string" && prefixes.some((prefix) => first.startsWith(prefix));
    },
  });
}

/** The record a list or a new row belongs to: exactly one id. */
export type WorkSubject = { customerId: string } | { leadId: string } | { projectId: string };
