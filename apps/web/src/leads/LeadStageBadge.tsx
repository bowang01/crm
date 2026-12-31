import { Badge } from "@mantine/core";
import type { LeadStageResponse } from "../api/generated/model";

/** The stage of a lead in the stage's colour. */
export function LeadStageBadge({ stage }: { stage: LeadStageResponse }) {
  return (
    <Badge color={stage.color} variant="light">
      {stage.name}
    </Badge>
  );
}
