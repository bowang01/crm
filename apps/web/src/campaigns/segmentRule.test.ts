import { describe, expect, it } from "vitest";
import { toRule, toValues } from "./segmentRule";

describe("segment rule", () => {
  it("drops the customer conditions when the audience is not customers", () => {
    const values = {
      ...toValues(undefined),
      stageId: "st-1",
      completed: "M11_12" as const,
      city: "  ",
    };

    expect(toRule(values)).toEqual({ who: "CUSTOMERS", stageId: "st-1", completed: "M11_12" });
    expect(toRule({ ...values, who: "EVERYONE" })).toEqual({ who: "EVERYONE" });
  });
});
