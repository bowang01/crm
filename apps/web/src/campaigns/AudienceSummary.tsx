import { Alert, List, Text } from "@mantine/core";
import { useTranslation } from "react-i18next";
import type { AudienceResponse } from "../api/generated/model";

/** How many a rule picks, how many of them can be sent marketing email, and why the others cannot. */
export function AudienceSummary({
  audience,
  previouslyReached = 0,
}: {
  audience: AudienceResponse;
  previouslyReached?: number;
}) {
  const { t } = useTranslation();
  const leftOut = [
    ["segment.notAsked", audience.notAsked],
    ["segment.unsubscribed", audience.unsubscribed],
    ["segment.noAddress", audience.noAddress],
    ["campaign.previouslyReached", previouslyReached],
  ] as const;
  return (
    <Alert color={audience.receiving > previouslyReached ? "blue" : "yellow"}>
      <Text size="sm" fw={600}>
        {t("segment.summary", {
          matched: audience.matched,
          receiving: Math.max(0, audience.receiving - previouslyReached),
        })}
      </Text>
      <List size="sm">
        {leftOut
          .filter(([, count]) => count > 0)
          .map(([key, count]) => (
            <List.Item key={key}>{t(key, { n: count })}</List.Item>
          ))}
      </List>
    </Alert>
  );
}
