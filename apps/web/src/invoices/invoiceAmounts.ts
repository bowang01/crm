import type { CreateInvoiceRequestTaxMode } from "../api/generated/model";

/**
 * The amounts of an invoice while it is written, calculated like Xero and the server (docs/domain-model.md,
 * "Invoices"): each line is rounded to cents half-up after its discount, and so is the GST of each line.
 * Integer arithmetic, so no floating-point cent is lost. Xero's answer is what counts.
 */
export interface InvoiceAmounts {
  lines: { amount: number; gst: number }[];
  subtotal: number;
  gst: number;
  total: number;
}

export interface AmountLine {
  quantity: number;
  unitPrice: number;
  discountPercent: number;
  /** A percentage, 15 for 15%. */
  taxRate: number;
}

export function invoiceAmounts(
  lines: AmountLine[],
  taxMode: CreateInvoiceRequestTaxMode,
): InvoiceAmounts {
  const cents = lines.map((line) => {
    // Quantity, price and the part left after the discount, each in 1/10,000ths
    const amount = halfUp(
      scaled(line.quantity, 10_000) *
        scaled(line.unitPrice, 10_000) *
        (10_000n - scaled(line.discountPercent, 100)),
      10_000_000_000n,
    );
    const rate = scaled(line.taxRate, 10_000);
    const gst =
      taxMode === "NO_TAX"
        ? 0n
        : taxMode === "EXCLUSIVE"
          ? halfUp(amount * rate, 1_000_000n)
          : amount - halfUp(amount * 1_000_000n, 1_000_000n + rate);
    return { amount, gst };
  });
  const sum = cents.reduce((all, line) => all + line.amount, 0n);
  const gst = cents.reduce((all, line) => all + line.gst, 0n);
  const subtotal = taxMode === "INCLUSIVE" ? sum - gst : sum;
  return {
    lines: cents.map((line) => ({ amount: toDollars(line.amount), gst: toDollars(line.gst) })),
    subtotal: toDollars(subtotal),
    gst: toDollars(gst),
    total: toDollars(subtotal + gst),
  };
}

/** A share of an amount in dollars, rounded to cents half-up. */
export function shareOf(amount: number, percent: number): number {
  return toDollars(halfUp(scaled(amount, 100) * scaled(percent, 100), 10_000n));
}

function scaled(value: number, factor: number): bigint {
  return BigInt(Math.round(value * factor));
}

function halfUp(value: bigint, divisor: bigint): bigint {
  const sign = value < 0n ? -1n : 1n;
  const magnitude = value * sign;
  return sign * ((magnitude + divisor / 2n) / divisor);
}

function toDollars(cents: bigint): number {
  return Number(cents) / 100;
}
