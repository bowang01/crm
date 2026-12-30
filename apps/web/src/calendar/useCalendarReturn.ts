import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useEffect } from "react";
import { useTranslation } from "react-i18next";
import { useSearchParams } from "react-router";
import { getGetCalendarConnectionQueryKey } from "../api/generated/endpoints/calendar-connection-controller/calendar-connection-controller";

/**
 * Microsoft sends the member back with ?calendar=connected or ?calendar=failed (docs/adr/0009). Shows the
 * result once and removes the parameter from the address.
 */
export function useCalendarReturn(): void {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [search, setSearch] = useSearchParams();
  const result = search.get("calendar");
  useEffect(() => {
    if (result !== "connected" && result !== "failed") return;
    notifications.show({
      color: result === "connected" ? "green" : "red",
      message: t(
        result === "connected"
          ? "calendarConnection.nowConnected"
          : "calendarConnection.connectFailed",
      ),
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
