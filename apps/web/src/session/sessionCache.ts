import type { QueryClient } from "@tanstack/react-query";
import { useEffect } from "react";
import { getGetSessionQueryKey } from "../api/generated/endpoints/session-controller/session-controller";
import type { SessionResponse } from "../api/generated/model";

const CHANNEL = "crm-session";

/**
 * After sign-in, sign-out or a tenant switch: forget every cached record of the previous session,
 * keep the new session if there is one, and tell the other open tabs to reload.
 */
export function startNewSession(queryClient: QueryClient, session?: SessionResponse): void {
  queryClient.clear();
  if (session !== undefined) {
    queryClient.setQueryData(getGetSessionQueryKey(), session);
  }
  if (typeof BroadcastChannel !== "undefined") {
    const channel = new BroadcastChannel(CHANNEL);
    channel.postMessage("changed");
    channel.close();
  }
}

/** Reloads this tab when another tab signs in, signs out or switches tenant. */
export function useReloadOnSessionChange(): void {
  useEffect(() => {
    if (typeof BroadcastChannel === "undefined") {
      return undefined;
    }
    const channel = new BroadcastChannel(CHANNEL);
    channel.onmessage = () => {
      window.location.reload();
    };
    return () => {
      channel.close();
    };
  }, []);
}
