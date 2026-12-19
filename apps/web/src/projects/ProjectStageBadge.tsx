import { Badge } from "@mantine/core";
import type { ProjectStageResponse } from "../api/generated/model";

/** The status of a project in the status's colour. */
export function ProjectStageBadge({ stage }: { stage: ProjectStageResponse }) {
  return (
    <Badge color={stage.color} variant="light">
      {stage.name}
    </Badge>
  );
}
