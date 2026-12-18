import type { QueryClient } from "@tanstack/react-query";
import {
  getGetCustomerQueryKey,
  getListCustomersQueryKey,
} from "../api/generated/endpoints/customer-controller/customer-controller";
import type { CustomerResponse } from "../api/generated/model";

/** After a customer changes, every list and detail that may show it is read again. */
export function refreshCustomers(queryClient: QueryClient): Promise<void> {
  return queryClient.invalidateQueries({ predicate: (query) => isCustomerKey(query.queryKey) });
}

/**
 * After a customer was deleted, or handed over out of the member's reach: its detail is dropped
 * instead of read again (that would answer 404 while the page is still open), the rest is refreshed.
 */
export function forgetCustomer(queryClient: QueryClient, id: string): Promise<void> {
  const gone = getGetCustomerQueryKey(id)[0];
  queryClient.removeQueries({ queryKey: getGetCustomerQueryKey(id), exact: true });
  return queryClient.invalidateQueries({
    predicate: (query) => isCustomerKey(query.queryKey) && query.queryKey[0] !== gone,
  });
}

/** A changed customer the member still sees: its detail takes the answer, the rest is refreshed. */
export function replaceCustomer(
  queryClient: QueryClient,
  customer: CustomerResponse,
): Promise<void> {
  const key = getGetCustomerQueryKey(customer.id);
  queryClient.setQueryData(key, customer);
  return queryClient.invalidateQueries({
    predicate: (query) => isCustomerKey(query.queryKey) && query.queryKey[0] !== key[0],
  });
}

function isCustomerKey(queryKey: readonly unknown[]): boolean {
  const [first] = queryKey;
  return typeof first === "string" && first.startsWith(getListCustomersQueryKey()[0]);
}
