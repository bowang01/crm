import type { QueryClient } from "@tanstack/react-query";
import { getListInvoicesQueryKey } from "../api/generated/endpoints/invoice-controller/invoice-controller";

/** Reloads the invoices of every project. */
export function refreshInvoices(queryClient: QueryClient): Promise<void> {
  return queryClient.invalidateQueries({
    queryKey: getListInvoicesQueryKey({ projectId: "" }).slice(0, 1),
  });
}
