import type { QueryClient } from "@tanstack/react-query";
import { getListQuotesQueryKey } from "../api/generated/endpoints/quote-controller/quote-controller";
import { refreshLeads } from "../leads/leadCache";

/**
 * After a quote is sent or answered, the quote lists and details are read again, and the leads too: a
 * new quote sets the lead's amount and may move its stage.
 */
export function refreshQuotes(queryClient: QueryClient): Promise<unknown> {
  const prefix = getListQuotesQueryKey()[0];
  return Promise.all([
    queryClient.invalidateQueries({
      predicate: (query) =>
        typeof query.queryKey[0] === "string" && query.queryKey[0].startsWith(prefix),
    }),
    refreshLeads(queryClient),
  ]);
}
