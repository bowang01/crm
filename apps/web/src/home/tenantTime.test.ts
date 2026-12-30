import { describe, expect, it } from "vitest";
import { startOfWeek } from "./tenantTime";

const ZONE = "Pacific/Auckland";

describe("startOfWeek", () => {
  it("goes back to Monday midnight in the time zone", () => {
    // Wednesday 30/12/2026; Monday 28/12/2026 00:00 in Auckland (NZDT, +13) is 27/12 11:00 UTC
    expect(startOfWeek("2026-12-30", ZONE)).toBe("2026-12-27T11:00:00.000Z");
  });

  it("keeps a Monday and takes a Sunday back six days", () => {
    expect(startOfWeek("2026-12-28", ZONE)).toBe("2026-12-27T11:00:00.000Z");
    expect(startOfWeek("2027-01-03", ZONE)).toBe("2026-12-27T11:00:00.000Z");
  });

  it("uses the offset of the Monday when the clocks change that week", () => {
    // Daylight saving ends on Sunday 04/04/2027; Monday 29/03 is still NZDT (+13)
    expect(startOfWeek("2027-04-04", ZONE)).toBe("2027-03-28T11:00:00.000Z");
  });
});
