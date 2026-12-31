import { describe, expect, it } from "vitest";
import { quoteAmounts } from "./quoteAmounts";

describe("quoteAmounts", () => {
  it("rounds each line half-up before GST, like the server", () => {
    const amounts = quoteAmounts(
      [
        { quantity: 1.005, unitPrice: 10.01 },
        { quantity: 2, unitPrice: 5 },
      ],
      true,
    );
    expect(amounts.lineTotals).toEqual([10.06, 10]);
    expect(amounts.subtotal).toBe(20.06);
    expect(amounts.gst).toBe(3.01);
    expect(amounts.total).toBe(23.07);
  });

  it("adds no GST when the business is not registered", () => {
    const amounts = quoteAmounts([{ quantity: 3.35, unitPrice: 0.3 }], false);
    expect(amounts.subtotal).toBe(1.01);
    expect(amounts.gst).toBe(0);
    expect(amounts.total).toBe(1.01);
  });
});
