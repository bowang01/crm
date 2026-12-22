import type { PublicQuoteResponse } from "../api/generated/model";

/** Whether the quote can be answered and what the customer sees instead when it cannot. */
export function answerState(quote: Pick<PublicQuoteResponse, "status" | "expired" | "canAnswer">) {
  if (quote.canAnswer) return "OPEN" as const;
  if (quote.status === "ACCEPTED") return "ACCEPTED" as const;
  if (quote.status === "DECLINED") return "DECLINED" as const;
  return quote.expired ? ("EXPIRED" as const) : ("CLOSED" as const);
}
