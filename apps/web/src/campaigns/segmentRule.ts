import type { SegmentRuleRequest, SegmentRuleResponse } from "../api/generated/model";

export const AUDIENCES = ["CUSTOMERS", "ENQUIRIES", "EVERYONE"] as const;
export const PERIODS = ["M0_1", "M1_3", "M3_6", "M6_11", "M11_12", "M12"] as const;

export type Audience = (typeof AUDIENCES)[number];
export type Period = (typeof PERIODS)[number];

export interface RuleValues {
  who: Audience;
  stageId: string | null;
  completed: Period | null;
  since: Period | null;
  sourceId: string | null;
  enquiryTypeId: string | null;
  city: string;
}

export function toValues(rule: SegmentRuleResponse | undefined): RuleValues {
  return {
    who: rule?.who ?? "CUSTOMERS",
    stageId: rule?.stageId ?? null,
    completed: rule?.completed ?? null,
    since: rule?.since ?? null,
    sourceId: rule?.sourceId ?? null,
    enquiryTypeId: rule?.enquiryTypeId ?? null,
    city: rule?.city ?? "",
  };
}

/** Conditions that are not set are left out; status and completed project exist for customers only. */
export function toRule(values: RuleValues): SegmentRuleRequest {
  const customers = values.who === "CUSTOMERS";
  const city = values.city.trim();
  return {
    who: values.who,
    ...(customers && values.stageId !== null ? { stageId: values.stageId } : {}),
    ...(customers && values.completed !== null ? { completed: values.completed } : {}),
    ...(values.since !== null ? { since: values.since } : {}),
    ...(values.sourceId !== null ? { sourceId: values.sourceId } : {}),
    ...(values.enquiryTypeId !== null ? { enquiryTypeId: values.enquiryTypeId } : {}),
    ...(city ? { city } : {}),
  };
}
