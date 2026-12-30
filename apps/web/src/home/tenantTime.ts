import dayjs from "dayjs";
import timezone from "dayjs/plugin/timezone";
import utc from "dayjs/plugin/utc";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";

dayjs.extend(utc);
dayjs.extend(timezone);

const DEFAULT_TIME_ZONE = "Pacific/Auckland";

/** The time zone of the current business; the home page shows its days and clocks. */
export function useTenantTimeZone(): string {
  return useGetSession().data?.currentTenant?.timeZone ?? DEFAULT_TIME_ZONE;
}

/** The first instant of the day after a day (yyyy-MM-dd) in the time zone; days with a clock change are not 24 hours. */
export function startOfNextDay(day: string, zone: string): string {
  return dayjs.tz(`${day} 00:00:00`, zone).add(1, "day").toISOString();
}

/** The first instant of the Monday on or before a day (yyyy-MM-dd) in the time zone; weeks start on Monday, as in the calendar. */
export function startOfWeek(day: string, zone: string): string {
  const start = dayjs.tz(`${day} 00:00:00`, zone);
  const sinceMonday = (start.day() + 6) % 7;
  return dayjs
    .tz(`${start.subtract(sinceMonday, "day").format("YYYY-MM-DD")} 00:00:00`, zone)
    .toISOString();
}

/** The wall clock of an instant in the time zone, as the schedule wants it (yyyy-MM-dd HH:mm:ss). */
export function wallClock(iso: string, zone: string): string {
  return dayjs(iso).tz(zone).format("YYYY-MM-DD HH:mm:ss");
}
