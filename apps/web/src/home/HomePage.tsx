import { Grid, Stack } from "@mantine/core";
import { useTranslation } from "react-i18next";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import { PoolWaitingCard } from "../pool/PoolWaitingCard";
import { useMayUsePool } from "../pool/useMayUsePool";
import { useFormatDay, useToday } from "../shared/format";
import { PageHeader } from "../shared/ui/PageHeader";
import { LeadLists, LeadTiles } from "./LeadFigures";
import { MeetingCalendar } from "./MeetingCalendar";
import { TodayPanels } from "./TodayPanels";

/**
 * Home as a dashboard that fits one screen: the lead figures (and the pool) in one row, then three
 * columns: the pipeline and follow-ups, what is due today, and a compact meeting calendar.
 */
export function HomePage() {
  const { t } = useTranslation();
  const session = useGetSession().data;
  const today = useToday()();
  const formatDay = useFormatDay();
  const mayUsePool = useMayUsePool();
  const firstName = session?.user.displayName.split(" ")[0] ?? "";
  const hour = Number(
    new Intl.DateTimeFormat("en-GB", {
      hour: "numeric",
      hourCycle: "h23",
      timeZone: session?.currentTenant?.timeZone ?? "Pacific/Auckland",
    }).format(new Date()),
  );
  const greeting = hour < 12 ? "morning" : hour < 18 ? "afternoon" : "evening";
  const scope = session?.currentTenant?.role.scope;

  return (
    <Stack gap="lg">
      <PageHeader
        title={t(`home.${greeting}`, { name: firstName })}
        description={[formatDay(today), scope === undefined ? undefined : t(`home.scope.${scope}`)]
          .filter((part) => part !== undefined)
          .join(". ")}
      />
      <LeadTiles {...(mayUsePool ? { extra: <PoolWaitingCard /> } : {})} />
      <Grid gap="lg">
        <Grid.Col span={{ base: 12, md: 6, lg: 4 }}>
          <LeadLists />
        </Grid.Col>
        <Grid.Col span={{ base: 12, md: 6, lg: 4 }}>
          <TodayPanels />
        </Grid.Col>
        <Grid.Col span={{ base: 12, lg: 4 }}>
          <MeetingCalendar />
        </Grid.Col>
      </Grid>
    </Stack>
  );
}
