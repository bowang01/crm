import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useEffect } from "react";
import { useTranslation } from "react-i18next";
import { useSearchParams } from "react-router";
import { getGetCalendarConnectionQueryKey } from "../api/generated/endpoints/calendar-connection-controller/calendar-connection-controller";

const RESULT_TEXTS = {
  connected: "calendarConnection.nowConnected",
  failed: "calendarConnection.connectFailed",
  // Google: the member signed in but left the calendar out on the consent screen (docs/adr/0020)
  noCalendarAccess: "calendarConnection.noCalendarAccess",
} as const;

function isResult(value: string | null): value is keyof typeof RESULT_TEXTS {
  return value !== null && Object.hasOwn(RESULT_TEXTS, value);
}

/**
 * The calendar service sends the member back with ?calendar=connected, failed or noCalendarAccess
 * (docs/adr/0009, 0020). Shows the result once and removes the parameter from the address.
 */
export function useCalendarReturn(): void {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [search, setSearch] = useSearchParams();
  const result = search.get("calendar");
  useEffect(() => {
    if (!isResult(result)) return;
    notifications.show({
      color: result === "connected" ? "green" : "red",
      message: t(RESULT_TEXTS[result]),
      // The member has to act on a refusal, so it stays until closed
      autoClose: result === "noCalendarAccess" ? false : undefined,
    });
    void queryClient.invalidateQueries({ queryKey: getGetCalendarConnectionQueryKey() });
    setSearch(
      (previous) => {
        const next = new URLSearchParams(previous);
        next.delete("calendar");
        return next;
      },
      { replace: true },
    );
  }, [result, queryClient, setSearch, t]);
}
