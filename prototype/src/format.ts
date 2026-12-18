import dayjs from "dayjs";
import timezone from "dayjs/plugin/timezone";
import utc from "dayjs/plugin/utc";
import { useMemo } from "react";
import { useStore } from "./store";

dayjs.extend(utc);
dayjs.extend(timezone);

export const DATE_FORMAT = "DD/MM/YYYY";
export const DATE_TIME_FORMAT = "DD/MM/YYYY h:mm A";
const WALL_CLOCK = "YYYY-MM-DD HH:mm:ss";

const money = new Intl.NumberFormat("en-NZ", { style: "currency", currency: "NZD" });

const wholeMoney = new Intl.NumberFormat("en-NZ", {
  style: "currency",
  currency: "NZD",
  maximumFractionDigits: 0,
});

let gstRate = 0.15;
/** A business that is not registered for GST charges none. */
export const setGstRate = (rate: number) => {
  gstRate = rate;
};
/** Adds GST, rounded to cents. */
export const withGst = (amount: number) => Math.round(amount * (1 + gstRate) * 100) / 100;
/** Finds a phone number however the spaces are typed. */
export const phoneMatches = (phone: string | undefined, term: string) => {
  const digits = term.replace(/\s/g, "");
  return digits !== "" && (phone?.replace(/\s/g, "").includes(digits) ?? false);
};

export const formatMoney = (amount: number) => money.format(amount);
/** Without cents, for headline figures. */
export const formatWholeMoney = (amount: number) => wholeMoney.format(amount);
/** For plain dates (YYYY-MM-DD), which have no time zone. */
export const formatDay = (value: string) => value.split("-").reverse().join("/");

/** Moments are shown and entered in the time zone of the tenant, not of the browser. */
export function useTime() {
  const { timeZone } = useStore().tenant;
  return useMemo(
    () => ({
      date: (iso: string) => dayjs(iso).tz(timeZone).format(DATE_FORMAT),
      dateTime: (iso: string) => dayjs(iso).tz(timeZone).format("DD/MM/YYYY, h:mm a"),
      /** The calendar day of a moment, YYYY-MM-DD. */
      day: (iso: string) => dayjs(iso).tz(timeZone).format("YYYY-MM-DD"),
      isThisMonth: (iso: string) =>
        dayjs(iso).tz(timeZone).format("YYYY-MM") === dayjs().tz(timeZone).format("YYYY-MM"),
      today: () => dayjs().tz(timeZone).format("YYYY-MM-DD"),
      hour: () => dayjs().tz(timeZone).hour(),
      longToday: () => dayjs().tz(timeZone).format("dddd, D MMMM YYYY"),
      /** The tenant's wall clock as text, which is what the date pickers work with. */
      pickerNow: () => dayjs().tz(timeZone).format(WALL_CLOCK),
      wallClock: (iso: string) => dayjs(iso).tz(timeZone).format(WALL_CLOCK),
      fromPicker: (value: string) => dayjs.tz(value, timeZone).toISOString(),
    }),
    [timeZone],
  );
}
