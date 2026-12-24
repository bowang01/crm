import type { QueryClient } from "@tanstack/react-query";

/** Reloads everything about invoices: the lists, whole invoices, and what is invoiced of each quote. */
export function refreshInvoices(queryClient: QueryClient): Promise<void> {
  return queryClient.invalidateQueries({
    predicate: ({ queryKey: [path] }) =>
      typeof path === "string" && path.startsWith("/api/v1/invoices"),
  });
}
