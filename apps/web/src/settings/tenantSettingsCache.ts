import type { QueryClient } from "@tanstack/react-query";

const TENANT_SETTINGS = "/api/v1/tenant-settings/";

/**
 * Company profile, numbering and customer lifecycle share one version (the tenant_settings row).
 * After saving one of them, the others are stale too, or their next save would be refused.
 */
export function invalidateTenantSettings(queryClient: QueryClient) {
  return queryClient.invalidateQueries({
    predicate: (query) => {
      const first = query.queryKey[0];
      return typeof first === "string" && first.startsWith(TENANT_SETTINGS);
    },
  });
}
