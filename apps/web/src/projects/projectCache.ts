import type { QueryClient } from "@tanstack/react-query";
import { refreshCustomers } from "../customers/customerCache";

/**
 * After a project changes, every project list, board and detail is read again, and the customers and
 * leads too: a project on its own can give an Enquiry only customer its owner, and a lead page shows its
 * project. The customer cache covers the project queries as well.
 */
export function refreshProjects(queryClient: QueryClient): Promise<void> {
  return refreshCustomers(queryClient);
}
