import { describe, expect, it } from "vitest";
import type { InvoiceFormResponse, InvoiceQuoteOptionResponse } from "../api/generated/model";
import { invoiceAmounts } from "./invoiceAmounts";
import {
  accountsOf,
  emptyLine,
  isNumber,
  linesOfDocument,
  linesOfQuote,
  numberOf,
  openAmount,
  openShare,
  ownForm,
  ownLine,
  toRequest,
  withAccount,
  withItem,
} from "./invoiceForm";

const xero: InvoiceFormResponse = {
  source: "XERO",
  gstRegistered: true,
  bankAccountMissing: false,
  currency: "NZD",
  issueDate: "2026-12-24",
  paymentDays: 20,
  salesAccountCode: "200",
  hiddenFields: [],
  brandingThemes: [],
  accounts: [
    { code: "200", name: "Sales", taxType: "OUTPUT2" },
    { code: "260", name: "Exports", taxType: "ZERORATED" },
  ],
  taxRates: [
    { taxType: "OUTPUT2", name: "15% GST on Income", ratePercent: 15 },
    { taxType: "ZERORATED", name: "Zero Rated", ratePercent: 0 },
    { taxType: "NONE", name: "No GST", ratePercent: 0 },
  ],
  items: [{ code: "LAB", name: "Labour", unitPrice: 95, accountCode: "260", taxType: "OUTPUT2" }],
  trackingCategories: [{ id: "r", name: "Region", options: [{ id: "n", name: "North" }] }],
};
const quote: InvoiceQuoteOptionResponse = {
  id: "q-1",
  number: "Q-0007",
  title: "Deck",
  status: "ACCEPTED",
  issueDate: "2026-12-01",
  subtotalExclGst: 1333.33,
  totalInclGst: 1533.33,
  gstRate: 0.15,
  invoicedExclGst: 0,
  lines: [{ description: "Deck boards", quantity: 2, unitPrice: 500 }],
};

describe("invoiceAmounts", () => {
  const line = (unitPrice: number, extra = {}) => ({
    quantity: 1,
    unitPrice,
    discountPercent: 0,
    taxRate: 15,
    ...extra,
  });

  it("rounds GST for each line, like Xero", () => {
    const amounts = invoiceAmounts([line(25.06), line(25.61), line(25.63)], "EXCLUSIVE");
    expect(amounts).toMatchObject({ subtotal: 76.3, gst: 11.44, total: 87.74 });
  });

  it("takes off the discount, and takes GST out of inclusive amounts", () => {
    expect(
      invoiceAmounts([line(100, { quantity: 10, discountPercent: 20 })], "EXCLUSIVE"),
    ).toMatchObject({ subtotal: 800, gst: 120, total: 920 });
    expect(invoiceAmounts([line(115)], "INCLUSIVE")).toMatchObject({
      subtotal: 100,
      gst: 15,
      total: 115,
    });
    expect(invoiceAmounts([line(115)], "NO_TAX")).toMatchObject({ gst: 0, total: 115 });
  });
});

describe("the invoice form", () => {
  it("is filled with the lines of the whole quote, or with one line for a share", () => {
    expect(linesOfQuote(xero, quote, 100, "share")).toMatchObject([
      { description: "Deck boards", quantity: 2, unitPrice: 500, accountCode: "200" },
    ]);
    expect(linesOfQuote(xero, quote, 40, "40% of it")).toMatchObject([
      { description: "40% of it", quantity: 1, unitPrice: 533.33, taxType: "OUTPUT2" },
    ]);
  });

  it("offers what is left of the quote to the cent", () => {
    const uneven = { ...quote, subtotalExclGst: 100000, invoicedExclGst: 12345.67 };
    expect(openShare(uneven)).toBe(87.65);
    expect(linesOfQuote(xero, uneven, 87.65, "rest", openAmount(uneven))).toMatchObject([
      { unitPrice: 87654.33 },
    ]);
  });

  it("counts numbers that are still being typed", () => {
    expect(numberOf("12.50")).toBe(12.5);
    expect(numberOf("5.")).toBe(5);
    expect(numberOf("")).toBe(0);
    expect(isNumber("")).toBe(false);
    expect(isNumber("-")).toBe(false);
  });

  it("starts with what is left of the quote", () => {
    expect(openShare(quote)).toBe(100);
    expect(openShare({ ...quote, subtotalExclGst: 1000, invoicedExclGst: 400 })).toBe(60);
    expect(openShare({ ...quote, subtotalExclGst: 1000, invoicedExclGst: 1200 })).toBe(100);
  });

  it("fills a line from an item, and an account brings its tax rate", () => {
    const line = emptyLine(xero, 0.15);
    expect(withAccount(line, "260", xero, 0.15).taxType).toBe("ZERORATED");
    expect(withItem(line, "LAB", xero, 0.15)).toMatchObject({
      itemCode: "LAB",
      description: "Labour",
      unitPrice: 95,
      accountCode: "260",
      taxType: "OUTPUT2",
    });
    // A business without GST never gets it through an account
    expect(withAccount(emptyLine(xero, 0), "200", xero, 0).taxType).toBe("NONE");
  });

  it("leaves out tracking that Xero no longer has", () => {
    const line = { ...emptyLine(xero, 0.15), tracking: { r: "n", gone: "x" } };
    expect(toRequest(line, xero).tracking).toEqual([{ categoryId: "r", optionId: "n" }]);
    expect(toRequest({ ...line, tracking: { r: "old" } }, xero).tracking).toEqual([]);
  });
});

describe("A draft made in the CRM", () => {
  it("fills the form with its lines and sends them back the same", () => {
    const [line] = linesOfDocument(xero, {
      id: "i-1",
      contactName: "Mia",
      fromXero: false,
      issueDate: "2026-12-24",
      dueDate: "2027-01-13",
      taxMode: "EXCLUSIVE",
      currency: "NZD",
      lines: [
        {
          description: "Labour",
          quantity: 3,
          unitPrice: 95,
          discountPercent: 10,
          taxType: "ZERORATED",
          taxAmount: 0,
          amount: 256.5,
          tracking: [],
        },
      ],
      subtotalExclGst: 256.5,
      gstAmount: 0,
      totalInclGst: 256.5,
      amountPaid: 0,
      amountDue: 256.5,
      hiddenFields: [],
      payments: [],
      version: 1,
    });
    expect(line && ownLine(line)).toEqual({
      description: "Labour",
      quantity: 3,
      unitPrice: 95,
      discountPercent: 10,
      taxType: "ZERORATED",
      tracking: [],
    });
  });
});

describe("ownForm", () => {
  it("leaves out what only Xero has, also when Xero was connected after the draft was made", () => {
    const form = ownForm(xero);
    expect(form.taxRates.map((rate) => rate.taxType)).toEqual(["OUTPUT2", "NONE"]);
    expect(form.hiddenFields).not.toContain("TAX_RATE");
    // The hidden account may not stop the member from saving
    expect(accountsOf(form).map((account) => account.code)).toEqual([
      emptyLine(form, 0.15).accountCode,
    ]);
    expect(ownForm({ ...xero, gstRegistered: false }).hiddenFields).toContain("TAX_RATE");
  });
});
