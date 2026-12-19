import type { QueryClient } from "@tanstack/react-query";
import { refreshCustomers } from "../customers/customerCache";

/**
 * After a lead changes, every lead list, board, detail and history is read again, and the customers too,
 * because a new lead can change its customer (owner, status, privacy notice). The customer refresh
 * covers both.
 */
export function refreshLeads(queryClient: QueryClient): Promise<void> {
  return refreshCustomers(queryClient);
}
