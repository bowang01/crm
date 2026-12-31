/** Why syncing with Xero fails, as the settings page names it (docs/adr/0015). */
export type SyncProblem = "RECONNECT" | "RATE_LIMITED" | "UNAVAILABLE" | "REFUSED";

/**
 * The problem to show for the code of the last failed sync. A refused token or a connection that needs reconnecting
 * both ask the admin to connect again; an unknown code reads as Xero refusing.
 */
export function syncProblem(code: string): SyncProblem {
  switch (code) {
    case "AUTH":
    case "RECONNECT_NEEDED":
      return "RECONNECT";
    case "RATE_LIMITED":
      return "RATE_LIMITED";
    case "UNAVAILABLE":
      return "UNAVAILABLE";
    default:
      return "REFUSED";
  }
}
