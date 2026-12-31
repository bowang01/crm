/**
 * Formats for the public pages a customer opens from a link. They have no session, so no tenant locale: the
 * defaults of the product (en-NZ), with the currency of the quote.
 */
const LOCALE = "en-NZ";

export function formatPublicMoney(amount: number, currency: string): string {
  return new Intl.NumberFormat(LOCALE, { style: "currency", currency }).format(amount);
}

export function formatPublicQuantity(quantity: number): string {
  return new Intl.NumberFormat(LOCALE, { maximumFractionDigits: 3 }).format(quantity);
}

export function formatPublicPercent(rate: number): string {
  return new Intl.NumberFormat(LOCALE, { style: "percent", maximumFractionDigits: 1 }).format(rate);
}

/** A calendar day (yyyy-MM-dd) as dd/MM/yyyy. */
export function formatPublicDay(day: string): string {
  return new Intl.DateTimeFormat(LOCALE, {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    timeZone: "UTC",
  }).format(new Date(`${day}T00:00:00Z`));
}
