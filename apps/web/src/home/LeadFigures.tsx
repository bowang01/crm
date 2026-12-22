import {
  Alert,
  Anchor,
  Avatar,
  Button,
  Card,
  Group,
  Loader,
  Progress,
  SimpleGrid,
  Stack,
  Text,
  ThemeIcon,
  Title,
} from "@mantine/core";
import { type LucideIcon, Percent, TrendingUp, Trophy } from "lucide-react";
import type { ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";
import { useGetLeadSummary } from "../api/generated/endpoints/lead-controller/lead-controller";
import { apiErrorKey } from "../api/http";
import { useFormatDay, useFormatMoney } from "../shared/format";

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
    <SimpleGrid cols={{ base: 1, sm: extra === undefined ? 3 : 4 }}>
      <Tile
        icon={TrendingUp}
        color="indigo"
        label={t("home.openQuotes")}
        value={formatMoney(data.openQuotesAmount)}
        note={t("home.leads", { count: data.openQuotesCount })}
      />
      <Tile
        icon={Trophy}
        color="teal"
        label={t("home.wonThisMonth")}
        value={formatMoney(data.wonThisMonthAmount)}
        note={t("home.leads", { count: data.wonThisMonthCount })}
      />
      <Tile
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
      <Card withBorder radius="md" padding="lg">
        <Group justify="space-between" mb="md">
          <Title order={4}>{t("home.pipeline")}</Title>
          <Text size="xs" c="dimmed">
            {t("home.exclGst")}
          </Text>
        </Group>
        <Stack gap="sm">
          {data.stages.map((stage) => (
            <div key={stage.id}>
              <Group justify="space-between">
                <Text size="sm">
                  {stage.name}{" "}
                  <Text span size="xs" c="dimmed">
                    {t("home.leads", { count: stage.count })}
                  </Text>
                </Text>
                <Text size="sm">
                  {stage.amount > 0 ? formatMoney(stage.amount) : t("home.noQuotes")}
                </Text>
              </Group>
              <Progress
                size="lg"
                radius="xl"
                color={stage.color}
                value={(stage.amount / highest) * 100}
                aria-label={stage.name}
              />
            </div>
          ))}
        </Stack>
      </Card>
      <Card withBorder radius="md" padding="lg">
        <Group justify="space-between" mb="md">
          <Title order={4}>
            {t("home.followUp")} ({data.followUpCount})
          </Title>
        </Group>
        {data.followUps.length === 0 && (
          <Text size="sm" c="dimmed">
            {t("home.nothingToFollowUp")}
          </Text>
        )}
        <Stack gap="sm">
          {data.followUps.map(({ lead, reason }) => (
            <Group key={lead.id} gap="sm" wrap="nowrap">
              <Avatar name={lead.personName} color="initials" size={36} />
              <div style={{ flex: 1, minWidth: 0 }}>
                <Anchor component={Link} to={`/leads/${lead.id}`} size="sm">
                  {lead.name}
                </Anchor>
                <Text size="xs" c={reason === "CLOSE_DATE_MISSED" ? "red" : "dimmed"}>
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
              <Text size="xs" c="dimmed">
                {lead.stage.name}
              </Text>
            </Group>
          ))}
        </Stack>
        {data.followUpCount > data.followUps.length && (
          <Text size="sm" mt="md" c="dimmed">
            {t("home.more", { count: data.followUpCount - data.followUps.length })}{" "}
            <Anchor component={Link} to="/leads" size="sm">
              {t("home.allLeads")}
            </Anchor>
          </Text>
        )}
      </Card>
    </Stack>
  );
}

function Tile(props: {
  icon: LucideIcon;
  color: string;
  label: string;
  value: string;
  note: string;
}) {
  return (
    <Card withBorder radius="md" padding="lg">
      <Group justify="space-between" align="flex-start" wrap="nowrap">
        <div>
          <Text size="sm" c="dimmed">
            {props.label}
          </Text>
          <Text fz={26} fw={700} lh={1.4}>
            {props.value}
          </Text>
          <Text size="xs" c="dimmed">
            {props.note}
          </Text>
        </div>
        <ThemeIcon variant="light" color={props.color} size={40}>
          <props.icon size={20} />
        </ThemeIcon>
      </Group>
    </Card>
  );
}
