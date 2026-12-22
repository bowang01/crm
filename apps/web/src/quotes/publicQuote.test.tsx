import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { PublicQuoteResponse } from "../api/generated/model";
import { mockApi } from "../test/mockApi";
import { renderApp } from "../test/renderApp";
import { answerState } from "./publicQuoteState";

afterEach(() => {
  vi.unstubAllGlobals();
});

const open: PublicQuoteResponse = {
  business: { name: "ABC Builders" },
  number: "Q-7",
  title: "Deck",
  customerName: "Aroha Smith",
  status: "SENT",
  issueDate: "2026-12-19",
  validUntil: "2027-01-18",
  expired: false,
  canAnswer: true,
  currency: "NZD",
  gstRate: 0.15,
  subtotalExclGst: 100,
  gstAmount: 15,
  totalInclGst: 115,
  lines: [{ description: "Labour", quantity: 1, unitPrice: 100, lineTotal: 100 }],
};

describe("answerState", () => {
  it("lets the customer answer only while the quote is open", () => {
    expect(answerState(open)).toBe("OPEN");
    expect(answerState({ ...open, status: "ACCEPTED", canAnswer: false })).toBe("ACCEPTED");
    expect(answerState({ ...open, status: "DECLINED", canAnswer: false })).toBe("DECLINED");
    expect(answerState({ ...open, expired: true, canAnswer: false })).toBe("EXPIRED");
    expect(answerState({ ...open, status: "SENT", expired: false, canAnswer: false })).toBe(
      "CLOSED",
    );
  });
});

describe("the quote page of a customer", () => {
  it("accepts only with the typed name and the tick, then shows the thanks", async () => {
    const user = userEvent.setup();
    const answers: unknown[] = [];
    mockApi({
      "GET /api/v1/public/quotes/tok": { body: open },
      "POST /api/v1/public/quotes/tok/answer": (body) => {
        answers.push(body);
        return { body: { ...open, status: "ACCEPTED", canAnswer: false } };
      },
    });
    renderApp("/q/tok");

    await user.click(await screen.findByRole("button", { name: "Accept quote" }));
    await user.click(
      within(screen.getByRole("dialog")).getByRole("button", { name: "Accept quote" }),
    );
    expect(await screen.findByText("Enter your name")).toBeInTheDocument();
    expect(answers).toHaveLength(0);

    await user.type(screen.getByLabelText("Your name"), "Aroha Smith");
    await user.click(
      within(screen.getByRole("dialog")).getByRole("button", { name: "Accept quote" }),
    );
    expect(await screen.findByText("Tick the box to accept")).toBeInTheDocument();
    expect(answers).toHaveLength(0);

    await user.click(screen.getByRole("checkbox"));
    await user.click(
      within(screen.getByRole("dialog")).getByRole("button", { name: "Accept quote" }),
    );

    await waitFor(() => {
      expect(answers).toEqual([{ answer: "ACCEPT", name: "Aroha Smith", confirmed: true }]);
    });
    expect(await screen.findByRole("status")).toHaveTextContent("You accepted this quote");
  });

  it("shows no buttons once the quote has expired", async () => {
    mockApi({
      "GET /api/v1/public/quotes/tok": { body: { ...open, expired: true, canAnswer: false } },
    });
    renderApp("/q/tok");

    expect(await screen.findByText("This quote has expired")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Accept quote" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Decline" })).not.toBeInTheDocument();
  });

  it("says the link does not work for an unknown link", async () => {
    mockApi({ "GET /api/v1/public/quotes/tok": { status: 404 } });
    renderApp("/q/tok");

    expect(await screen.findByText(/This link does not work/)).toBeInTheDocument();
  });

  it("sends the reason of a decline only when one was typed", async () => {
    const user = userEvent.setup();
    const sent: unknown[] = [];
    mockApi({
      "GET /api/v1/public/quotes/tok": { body: open },
      "POST /api/v1/public/quotes/tok/answer": (body) => {
        sent.push(body);
        return { body: { ...open, status: "DECLINED", canAnswer: false } };
      },
    });
    renderApp("/q/tok");

    await user.click(await screen.findByRole("button", { name: "Decline" }));
    await user.click(screen.getByRole("button", { name: "Decline quote" }));

    await waitFor(() => {
      expect(sent).toEqual([{ answer: "DECLINE", confirmed: false }]);
    });
  });
});
