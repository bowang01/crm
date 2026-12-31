import {
  Alert,
  Anchor,
  Avatar,
  Box,
  Button,
  Group,
  Loader,
  SimpleGrid,
  Stack,
  Text,
  Tooltip,
} from "@mantine/core";
import { Percent, TrendingUp, Trophy } from "lucide-react";
import type { ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";
import { useGetLeadSummary } from "../api/generated/endpoints/lead-controller/lead-controller";
import { apiErrorKey } from "../api/http";
import { useFormatDay, useFormatMoney } from "../shared/format";
import { KpiCard } from "../shared/ui/KpiCard";
import { SectionCard } from "../shared/ui/SectionCard";

/**
 * The figures over the leads the member may open, as three tiles; extra (the pool) joins their row.
 * LeadLists shows the rest of the same summary, which is fetched once.
 */
export function LeadTiles({ extra }: { extra?: ReactNode }) {
  const { t } = useTranslation();
  const summary = useGetLeadSummary();
  const formatMoney = useFormatMoney();

  // The pool does not depend on the leads, so it shows while they load or fail
  if (summary.isPending) {
    return (
      <Stack gap="md">
        <Loader size="sm" aria-label={t("common.loading")} />
        {extra}
      </Stack>
    );
  }
  if (summary.isError) {
    return (
      <Stack gap="md">
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(summary.error))}
            <Button size="xs" variant="default" onClick={() => void summary.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
        {extra}
      </Stack>
    );
  }
  const data = summary.data;
  const decided = data.wonCount + data.lostCount;

  return (
    <SimpleGrid cols={{ base: 1, xs: 2, lg: extra === undefined ? 3 : 4 }} spacing="md">
      <KpiCard
        icon={TrendingUp}
        color="blue"
        label={t("home.openQuotes")}
        value={formatMoney(data.openQuotesAmount)}
        note={t("home.leads", { count: data.openQuotesCount })}
      />
      <KpiCard
        icon={Trophy}
        color="teal"
        label={t("home.wonThisMonth")}
        value={formatMoney(data.wonThisMonthAmount)}
        note={t("home.leads", { count: data.wonThisMonthCount })}
      />
      <KpiCard
        icon={Percent}
        color="orange"
        label={t("home.winRate")}
        value={decided === 0 ? "–" : `${Math.round((data.wonCount / decided) * 100)}%`}
        note={
          decided === 0
            ? t("home.noClosed")
            : t("home.winRateNote", { won: data.wonCount, lost: data.lostCount })
        }
      />
      {extra}
    </SimpleGrid>
  );
}

/** The pipeline and the follow-up list, one under the other; errors show in LeadTiles. */
export function LeadLists() {
  const { t } = useTranslation();
  const summary = useGetLeadSummary();
  const formatMoney = useFormatMoney();
  const formatDay = useFormatDay();

  if (summary.data === undefined) {
    return null;
  }
  const data = summary.data;
  const highest = Math.max(1, ...data.stages.map((stage) => stage.amount));

  return (
    <Stack gap="md">
      <SectionCard title={t("home.pipeline")} aside={t("home.exclGst")}>
        {/* One series, so one hue: the length carries the amount, the label names the stage */}
        <Stack gap="md">
          {data.stages.map((stage) => {
            const share = (stage.amount / highest) * 100;
            return (
              <Tooltip
                key={stage.id}
                position="top-start"
                label={t("home.stageTooltip", {
                  stage: stage.name,
                  amount: stage.amount > 0 ? formatMoney(stage.amount) : t("home.noQuotes"),
                  leads: t("home.leads", { count: stage.count }),
                })}
              >
                <Box>
                  <Group justify="space-between" wrap="nowrap" mb={6}>
                    <Group gap={8} wrap="nowrap" style={{ minWidth: 0 }}>
                      <Box
                        w={8}
                        h={8}
                        style={{
                          borderRadius: 999,
                          flexShrink: 0,
                          background: `var(--mantine-color-${stage.color}-filled, var(--mantine-color-gray-5))`,
                        }}
                        aria-hidden
                      />
                      <Text size="sm" fw={500} truncate>
                        {stage.name}
                      </Text>
                      <Text size="xs" c="dimmed" style={{ whiteSpace: "nowrap" }}>
                        {t("home.leads", { count: stage.count })}
                      </Text>
                    </Group>
                    <Text
                      size="sm"
                      fw={500}
                      className="crm-figure"
                      style={{ whiteSpace: "nowrap" }}
                    >
                      {stage.amount > 0 ? formatMoney(stage.amount) : t("home.noQuotes")}
                    </Text>
                  </Group>
                  {/* The text above carries the figures; the bar only shows them relative to each other */}
                  <Box
                    aria-hidden
                    h={8}
                    bg="var(--mantine-primary-color-light)"
                    style={{ borderRadius: 999, overflow: "hidden" }}
                  >
                    <Box
                      h="100%"
                      w={`${share}%`}
                      bg="var(--mantine-primary-color-filled)"
                      style={{ borderRadius: 999, transition: "width 200ms ease" }}
                    />
                  </Box>
                </Box>
              </Tooltip>
            );
          })}
        </Stack>
      </SectionCard>
      <SectionCard
        title={`${t("home.followUp")} (${data.followUpCount})`}
        aside={
          <Anchor component={Link} to="/leads" size="sm">
            {t("home.allLeads")}
          </Anchor>
        }
      >
        {data.followUps.length === 0 && (
          <Text size="sm" c="dimmed">
            {t("home.nothingToFollowUp")}
          </Text>
        )}
        <Stack gap="md">
          {data.followUps.map(({ lead, reason }) => (
            <Group key={lead.id} gap="sm" wrap="nowrap">
              <Avatar name={lead.personName} color="initials" size={36} />
              <div style={{ flex: 1, minWidth: 0 }}>
                <Anchor component={Link} to={`/leads/${lead.id}`} size="sm" fw={500}>
                  {lead.name}
                </Anchor>
                <Text size="xs" c={reason === "CLOSE_DATE_MISSED" ? "red" : "dimmed"} truncate>
                  {[
                    lead.personName,
                    reason === "CLOSE_DATE_MISSED"
                      ? t("home.closeMissed", { date: formatDay(lead.expectedCloseDate ?? "") })
                      : t("home.waiting", { date: formatDay(lead.createdAt.slice(0, 10)) }),
                    lead.owner?.name,
                  ]
                    .filter((part) => part !== undefined)
                    .join(" · ")}
                </Text>
              </div>
              <Text size="xs" c="dimmed" style={{ whiteSpace: "nowrap" }}>
                {lead.stage.name}
              </Text>
            </Group>
          ))}
        </Stack>
        {data.followUpCount > data.followUps.length && (
          <Text size="sm" mt="md" c="dimmed">
            {t("home.more", { count: data.followUpCount - data.followUps.length })}
          </Text>
        )}
      </SectionCard>
    </Stack>
  );
}
