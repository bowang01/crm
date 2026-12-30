import dayjs from "dayjs";
import timezone from "dayjs/plugin/timezone";
import utc from "dayjs/plugin/utc";
import type { WorkSubject } from "./workCache";

dayjs.extend(utc);
dayjs.extend(timezone);

/** Where a new meeting starts: a wall-clock time (YYYY-MM-DD HH:mm:ss) in the business's time zone. */
export interface MeetingDraft {
  startsAt: string;
  durationMinutes: number;
}

const MIN_MINUTES = 5;
const MAX_MINUTES = 24 * 60;
const DEFAULT_MINUTES = 60;
/** When a meeting planned on a whole day starts. */
const DAY_START = "09:00:00";

/** A meeting for a clicked or dragged range of the calendar; a range of under five minutes gets an hour. */
export function slotDraft(start: string, end: string): MeetingDraft {
  const minutes = dayjs(end).diff(dayjs(start), "minute");
  return {
    startsAt: dayjs(start).format("YYYY-MM-DD HH:mm:ss"),
    durationMinutes: minutes < MIN_MINUTES ? DEFAULT_MINUTES : Math.min(minutes, MAX_MINUTES),
  };
}

/** A meeting for a whole day (YYYY-MM-DD, or a date-time of which the day counts): 9 am for an hour. */
export function dayDraft(day: string): MeetingDraft {
  return { startsAt: `${day.slice(0, 10)} ${DAY_START}`, durationMinutes: DEFAULT_MINUTES };
}

/** The instant of a wall-clock time in the time zone, as the API takes it. */
export function toInstant(wallClockTime: string, zone: string): string {
  return dayjs.tz(wallClockTime, zone).toISOString();
}

/**
 * The record a meeting is planned on: the chosen lead or project ("lead:id", "project:id"),
 * otherwise the customer itself.
 */
export function recordSubject(customerId: string, record: string | null): WorkSubject {
  if (record?.startsWith("lead:")) return { leadId: record.slice("lead:".length) };
  if (record?.startsWith("project:")) return { projectId: record.slice("project:".length) };
  return { customerId };
}
