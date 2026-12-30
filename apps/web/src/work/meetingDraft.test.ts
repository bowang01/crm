import { describe, expect, it } from "vitest";
import { dayDraft, recordSubject, slotDraft, toInstant } from "./meetingDraft";

describe("meeting drafts from the calendar", () => {
  it("takes the start and the length of a clicked or dragged range", () => {
    expect(slotDraft("2026-12-31 09:00:00", "2026-12-31 10:30:00")).toEqual({
      startsAt: "2026-12-31 09:00:00",
      durationMinutes: 90,
    });
  });

  it("gives a range of under five minutes an hour, and a longer one at most a day", () => {
    expect(slotDraft("2026-12-31 09:00:00", "2026-12-31 09:00:00").durationMinutes).toBe(60);
    expect(slotDraft("2026-12-31 09:00:00", "2027-01-03 09:00:00").durationMinutes).toBe(1440);
  });

  it("starts a meeting planned on a day at 9 am for an hour", () => {
    expect(dayDraft("2026-12-31")).toEqual({
      startsAt: "2026-12-31 09:00:00",
      durationMinutes: 60,
    });
    expect(dayDraft("2026-12-31 00:00:00").startsAt).toBe("2026-12-31 09:00:00");
  });

  it("reads the wall-clock time in the business's time zone, not the computer's", () => {
    // Auckland is on daylight time (UTC+13) at the end of December
    expect(toInstant("2026-12-31 09:00:00", "Pacific/Auckland")).toBe("2026-12-30T20:00:00.000Z");
    expect(toInstant("2026-06-30 09:00:00", "Pacific/Auckland")).toBe("2026-06-29T21:00:00.000Z");
  });

  it("puts the meeting on the chosen lead or project, otherwise on the customer", () => {
    expect(recordSubject("c-1", null)).toEqual({ customerId: "c-1" });
    expect(recordSubject("c-1", "lead:l-1")).toEqual({ leadId: "l-1" });
    expect(recordSubject("c-1", "project:p-1")).toEqual({ projectId: "p-1" });
  });
});
