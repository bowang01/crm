import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";

const DEFAULT_LOCALE = "en-NZ";
const DEFAULT_CURRENCY = "NZD";

/** Formats amounts in the currency and locale of the current tenant (default NZD, en-NZ). */
export function useFormatMoney(): (amount: number) => string {
  const tenant = useGetSession().data?.currentTenant;
  const format = new Intl.NumberFormat(tenant?.locale ?? DEFAULT_LOCALE, {
    style: "currency",
    currency: tenant?.currency ?? DEFAULT_CURRENCY,
  });
  return (amount) => format.format(amount);
}

/** Formats a price for one unit, which can have up to 4 decimals, in the currency of the current tenant. */
export function useFormatUnitPrice(): (price: number) => string {
  const tenant = useGetSession().data?.currentTenant;
  const format = new Intl.NumberFormat(tenant?.locale ?? DEFAULT_LOCALE, {
    style: "currency",
    currency: tenant?.currency ?? DEFAULT_CURRENCY,
    maximumFractionDigits: 4,
  });
  return (price) => format.format(price);
}

/** Formats a quantity with up to 3 decimals in the tenant locale. */
export function useFormatQuantity(): (quantity: number) => string {
  const tenant = useGetSession().data?.currentTenant;
  const format = new Intl.NumberFormat(tenant?.locale ?? DEFAULT_LOCALE, {
    maximumFractionDigits: 3,
  });
  return (quantity) => format.format(quantity);
}

/** Formats a rate such as 0.15 as a percent (15%) in the tenant locale. */
export function useFormatPercent(): (rate: number) => string {
  const tenant = useGetSession().data?.currentTenant;
  const format = new Intl.NumberFormat(tenant?.locale ?? DEFAULT_LOCALE, {
    style: "percent",
    maximumFractionDigits: 1,
  });
  return (rate) => format.format(rate);
}

/** What a money NumberInput shows: the tenant's currency symbol and separators. */
export interface MoneyInputProps {
  prefix?: string;
  suffix?: string;
  thousandSeparator: string;
  decimalSeparator: string;
}

export function useMoneyInputProps(): MoneyInputProps {
  const tenant = useGetSession().data?.currentTenant;
  const parts = new Intl.NumberFormat(tenant?.locale ?? DEFAULT_LOCALE, {
    style: "currency",
    currency: tenant?.currency ?? DEFAULT_CURRENCY,
  }).formatToParts(1234.5);
  const symbolIndex = parts.findIndex((part) => part.type === "currency");
  const numberIndex = parts.findIndex((part) => part.type === "integer");
  const symbol = parts[symbolIndex]?.value ?? "";
  const separators = {
    thousandSeparator: parts.find((part) => part.type === "group")?.value ?? ",",
    decimalSeparator: parts.find((part) => part.type === "decimal")?.value ?? ".",
  };
  return symbolIndex < numberIndex
    ? { prefix: symbol, ...separators }
    : { suffix: ` ${symbol}`, ...separators };
}

/** Formats a time as a date (dd/MM/yyyy in en-NZ) in the tenant's time zone and locale. */
export function useFormatDate(): (iso: string) => string {
  const tenant = useGetSession().data?.currentTenant;
  const format = new Intl.DateTimeFormat(tenant?.locale ?? DEFAULT_LOCALE, {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    timeZone: tenant?.timeZone ?? "Pacific/Auckland",
  });
  return (iso) => format.format(new Date(iso));
}

/** Formats a calendar day (yyyy-MM-dd, no time zone) as dd/MM/yyyy in the tenant locale. */
export function useFormatDay(): (day: string) => string {
  const tenant = useGetSession().data?.currentTenant;
  const format = new Intl.DateTimeFormat(tenant?.locale ?? DEFAULT_LOCALE, {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    timeZone: "UTC",
  });
  return (day) => format.format(new Date(`${day}T00:00:00Z`));
}

/** Today as yyyy-MM-dd in the tenant's time zone. */
export function useToday(): () => string {
  const tenant = useGetSession().data?.currentTenant;
  const format = new Intl.DateTimeFormat("en-CA", {
    timeZone: tenant?.timeZone ?? "Pacific/Auckland",
  });
  return () => format.format(new Date());
}

/** Date and time in the tenant's time zone. */
export function useFormatDateTime(): (iso: string) => string {
  const tenant = useGetSession().data?.currentTenant;
  const format = new Intl.DateTimeFormat(tenant?.locale ?? DEFAULT_LOCALE, {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    hour: "numeric",
    minute: "2-digit",
    timeZone: tenant?.timeZone ?? "Pacific/Auckland",
  });
  return (iso) => format.format(new Date(iso));
}
