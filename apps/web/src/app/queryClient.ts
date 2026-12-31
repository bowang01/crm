import { MutationCache, QueryCache, QueryClient } from "@tanstack/react-query";
import { getGetSessionQueryKey } from "../api/generated/endpoints/session-controller/session-controller";
import { ApiError } from "../api/http";

export function createQueryClient(): QueryClient {
  // A 401 on any other request means the session ended: reload the session, so the app shows sign-in
  const reloadSessionAfter401 = (error: unknown, isSessionQuery: boolean) => {
    if (error instanceof ApiError && error.status === 401 && !isSessionQuery) {
      void queryClient.invalidateQueries({ queryKey: getGetSessionQueryKey() });
    }
  };
  const queryClient: QueryClient = new QueryClient({
    queryCache: new QueryCache({
      onError: (error, query) => {
        reloadSessionAfter401(error, query.queryKey[0] === getGetSessionQueryKey()[0]);
      },
    }),
    mutationCache: new MutationCache({
      onError: (error) => {
        reloadSessionAfter401(error, false);
      },
    }),
    defaultOptions: {
      queries: {
        staleTime: 30_000,
        // Retry only failures that may pass on a second try: network errors and 5xx
        retry: (failureCount, error) =>
          failureCount < 2 && !(error instanceof ApiError && error.status < 500),
      },
    },
  });
  return queryClient;
}
