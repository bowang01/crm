import { describe, expect, it } from "vitest";
import { recordPath, replyRecord, replySubject } from "./thread";

describe("replySubject", () => {
  it("adds Re: once", () => {
    expect(replySubject("Deck quote")).toBe("Re: Deck quote");
    expect(replySubject("RE: Deck quote")).toBe("RE: Deck quote");
    expect(replySubject(undefined)).toBe("Re:");
  });
});

describe("replyRecord and recordPath", () => {
  it("prefer the lead, then the project, then the customer", () => {
    const won = { customerId: "c", leadId: "l", projectId: "p" };
    const project = { customerId: "c", projectId: "p" };
    const customer = { customerId: "c" };

    expect(replyRecord(won)).toEqual({ leadId: "l" });
    expect(replyRecord(project)).toEqual({ projectId: "p" });
    expect(replyRecord(customer)).toEqual({ customerId: "c" });
    expect(replyRecord(undefined)).toBeUndefined();
    expect(recordPath(project)).toBe("/projects/p");
    expect(recordPath(customer)).toBe("/customers/c");
  });
});
