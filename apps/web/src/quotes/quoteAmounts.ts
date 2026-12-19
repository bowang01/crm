/**
 * The amounts of a quote while it is written, rounded like the server (docs/domain-model.md, "Quotes"):
 * each line to cents half-up, the subtotal is the sum of the lines, GST on the subtotal, half-up. Integer
 * arithmetic, so no floating-point cent is lost. The server's answer is what counts.
 */
export interface QuoteAmounts {
  lineTotals: number[];
  subtotal: number;
  gst: number;
  total: number;
}

export const GST_RATE = 0.15;

export function quoteAmounts(
  lines: { quantity: number; unitPrice: number }[],
  gstRegistered: boolean,
): QuoteAmounts {
  const lineCents = lines.map((line) => {
    // quantity in thousandths times price in cents is in 1/100,000ths of a dollar
    const product =
      BigInt(Math.round(line.quantity * 1000)) * BigInt(Math.round(line.unitPrice * 100));
    return halfUp(product, 1000n);
  });
  const subtotal = lineCents.reduce((sum, cents) => sum + cents, 0n);
  const gst = gstRegistered ? halfUp(subtotal * 1500n, 10000n) : 0n;
  return {
    lineTotals: lineCents.map(toDollars),
    subtotal: toDollars(subtotal),
    gst: toDollars(gst),
    total: toDollars(subtotal + gst),
  };
}

function halfUp(value: bigint, divisor: bigint): bigint {
  const sign = value < 0n ? -1n : 1n;
  const magnitude = value * sign;
  return sign * ((magnitude + divisor / 2n) / divisor);
}

function toDollars(cents: bigint): number {
  return Number(cents) / 100;
}
