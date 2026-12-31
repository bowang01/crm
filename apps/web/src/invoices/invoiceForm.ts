import type {
  InvoiceAccount,
  InvoiceDocumentResponse,
  InvoiceFormResponse,
  InvoiceLineRequest,
  InvoiceQuoteOptionResponse,
  InvoiceTaxRate,
} from "../api/generated/model";
import { shareOf } from "./invoiceAmounts";

/** One line of the form. Number fields hold an empty string while they are empty. */
export interface LineValues {
  key: string;
  itemCode: string | null;
  description: string;
  quantity: number | string;
  unitPrice: number | string;
  discountPercent: number | string;
  accountCode: string | null;
  taxType: string | null;
  /** The chosen option of each tracking category, by category id. */
  tracking: Record<string, string | null>;
}

const GST_ON_INCOME = "OUTPUT2";
const NO_GST = "NONE";

/** The tax rates to choose from; without Xero's list the two the CRM knows. */
export function taxRatesOf(form: InvoiceFormResponse): InvoiceTaxRate[] {
  return form.taxRates.length > 0
    ? form.taxRates
    : [
        { taxType: GST_ON_INCOME, name: "15% GST on Income", ratePercent: 15 },
        { taxType: NO_GST, name: "No GST", ratePercent: 0 },
      ];
}

/** The accounts to choose from; without Xero's list only the default account of the settings. */
export function accountsOf(form: InvoiceFormResponse): InvoiceAccount[] {
  return form.accounts.length > 0 ? form.accounts : [{ code: form.salesAccountCode, name: "" }];
}

export function emptyLine(form: InvoiceFormResponse, gstRate: number): LineValues {
  return {
    key: crypto.randomUUID(),
    itemCode: null,
    description: "",
    quantity: 1,
    unitPrice: "",
    discountPercent: "",
    accountCode: form.salesAccountCode,
    taxType: gstRate > 0 ? GST_ON_INCOME : NO_GST,
    tracking: {},
  };
}

/**
 * The lines of the whole quote, or one line for a share of it (a deposit or a progress payment). amount is what
 * that line comes to when it is known better than by its rounded percentage.
 */
export function linesOfQuote(
  form: InvoiceFormResponse,
  quote: InvoiceQuoteOptionResponse,
  sharePercent: number,
  shareDescription: string,
  amount = shareOf(quote.subtotalExclGst, sharePercent),
): LineValues[] {
  const empty = () => emptyLine(form, quote.gstRate);
  if (sharePercent < 100) {
    return [
      {
        ...empty(),
        description: shareDescription,
        unitPrice: amount,
      },
    ];
  }
  return quote.lines.map((line) => ({ ...empty(), ...line }));
}

/** The form of an invoice made in the CRM, also when Xero was connected after the draft was made. */
export function ownForm(form: InvoiceFormResponse): InvoiceFormResponse {
  return {
    ...form,
    source: "CRM",
    salesAccountCode: "",
    hiddenFields: [
      "BRANDING_THEME",
      "ITEM",
      "ACCOUNT",
      "TRACKING",
      ...(form.gstRegistered ? [] : (["TAX_RATE", "TAX_AMOUNT"] as const)),
    ],
    brandingThemes: [],
    accounts: [],
    items: [],
    trackingCategories: [],
    taxRates: [
      { taxType: GST_ON_INCOME, name: "15% GST", ratePercent: 15 },
      { taxType: NO_GST, name: "No GST", ratePercent: 0 },
    ],
  };
}

/** The lines of a draft made in the CRM, to change them. */
export function linesOfDocument(
  form: InvoiceFormResponse,
  document: InvoiceDocumentResponse,
): LineValues[] {
  // A draft without tax has no real rates yet; its lines get the usual one for when the member adds GST
  const withoutTax = document.taxMode === "NO_TAX";
  return document.lines.map((line) => {
    const empty = emptyLine(form, form.gstRegistered ? 0.15 : 0);
    return {
      ...empty,
      description: line.description,
      quantity: line.quantity ?? 0,
      unitPrice: line.unitPrice ?? 0,
      discountPercent: line.discountPercent === 0 ? "" : line.discountPercent,
      taxType: withoutTax ? empty.taxType : (line.taxType ?? empty.taxType),
    };
  });
}

/** A line of a draft made in the CRM as it is sent: without what only Xero has. */
export function ownLine(line: LineValues): InvoiceLineRequest {
  return {
    description: line.description.trim(),
    quantity: numberOf(line.quantity),
    unitPrice: numberOf(line.unitPrice),
    discountPercent: numberOf(line.discountPercent),
    taxType: line.taxType ?? undefined,
    tracking: [],
  };
}

/** What is left of the quote as a percentage; the whole of it when nothing or everything is invoiced. */
export function openShare(quote: InvoiceQuoteOptionResponse): number {
  if (quote.subtotalExclGst <= 0) {
    return 100;
  }
  const left = 100 - (quote.invoicedExclGst / quote.subtotalExclGst) * 100;
  const rounded = Math.round(left * 100) / 100;
  return rounded > 0 && rounded < 100 ? rounded : 100;
}

/** What is left of the quote to the cent. */
export function openAmount(quote: InvoiceQuoteOptionResponse): number {
  return Math.round((quote.subtotalExclGst - quote.invoicedExclGst) * 100) / 100;
}

/** Choosing an item fills the line with what Xero has for it, like in Xero. */
export function withItem(
  line: LineValues,
  itemCode: string | null,
  form: InvoiceFormResponse,
  gstRate: number,
): LineValues {
  const item = form.items.find((known) => known.code === itemCode);
  if (item === undefined) {
    return { ...line, itemCode: null };
  }
  const filled = {
    ...line,
    itemCode: item.code,
    description: item.description ?? item.name,
    unitPrice: item.unitPrice ?? line.unitPrice,
  };
  const known = accountsOf(form).some((account) => account.code === item.accountCode);
  const booked = known ? withAccount(filled, item.accountCode ?? null, form, gstRate) : filled;
  return withTaxType(booked, item.taxType, form, gstRate);
}

/** Choosing an account also chooses its usual tax rate, like in Xero. */
export function withAccount(
  line: LineValues,
  accountCode: string | null,
  form: InvoiceFormResponse,
  gstRate: number,
): LineValues {
  const account = form.accounts.find((known) => known.code === accountCode);
  return withTaxType({ ...line, accountCode }, account?.taxType, form, gstRate);
}

/** A quote without GST stays without it: the business is not registered. */
function withTaxType(
  line: LineValues,
  taxType: string | undefined,
  form: InvoiceFormResponse,
  gstRate: number,
): LineValues {
  return gstRate > 0 && taxRatesOf(form).some((rate) => rate.taxType === taxType)
    ? { ...line, taxType: taxType ?? line.taxType }
    : line;
}

/** Whether a number field holds a number; while typing it is text, such as "12.50" or "5.". */
export function isNumber(value: number | string): boolean {
  return value !== "" && Number.isFinite(Number(value));
}

export function numberOf(value: number | string): number {
  return isNumber(value) ? Number(value) : 0;
}

/** A line as it is sent; what Xero no longer has (an item or a tracking option) is left out. */
export function toRequest(line: LineValues, form: InvoiceFormResponse): InvoiceLineRequest {
  const item = form.items.find((known) => known.code === line.itemCode);
  return {
    itemCode: item?.code,
    description: line.description.trim(),
    quantity: numberOf(line.quantity),
    unitPrice: numberOf(line.unitPrice),
    discountPercent: numberOf(line.discountPercent),
    accountCode: line.accountCode ?? undefined,
    taxType: line.taxType ?? undefined,
    tracking: form.trackingCategories.flatMap((category) => {
      const optionId = line.tracking[category.id];
      return category.options.some((option) => option.id === optionId) && optionId
        ? [{ categoryId: category.id, optionId }]
        : [];
    }),
  };
}
