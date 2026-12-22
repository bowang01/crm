import { SimpleGrid, Stack, Text, Title } from "@mantine/core";
import { useTranslation } from "react-i18next";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import { PoolWaitingCard } from "../pool/PoolWaitingCard";
import { useMayUsePool } from "../pool/useMayUsePool";
import { useFormatDay, useToday } from "../shared/format";
import { LeadLists, LeadTiles } from "./LeadFigures";
import { MeetingCalendar } from "./MeetingCalendar";
import { TodayPanels } from "./TodayPanels";

/**
 * Home, in the order of the prototype: the lead figures (and the pool) in one row, the meeting calendar,
 * then the pipeline and follow-ups beside what is due today.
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
      <div>
        <Title order={2}>{t(`home.${greeting}`, { name: firstName })}</Title>
        <Text size="sm" c="dimmed">
          {[formatDay(today), scope === undefined ? undefined : t(`home.scope.${scope}`)]
            .filter((part) => part !== undefined)
            .join(". ")}
        </Text>
      </div>
      <LeadTiles {...(mayUsePool ? { extra: <PoolWaitingCard /> } : {})} />
      <MeetingCalendar />
      <SimpleGrid cols={{ base: 1, md: 2 }}>
        <LeadLists />
        <TodayPanels />
      </SimpleGrid>
    </Stack>
  );
}
