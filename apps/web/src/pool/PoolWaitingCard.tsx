import { Anchor, Card, Group, Text, ThemeIcon } from "@mantine/core";
import { Inbox } from "lucide-react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";
import { useGetPoolSummary } from "../api/generated/endpoints/pool-controller/pool-controller";
import { useMayUsePool } from "./useMayUsePool";

/** Home: how many enquiries wait in the pool. Only for roles that may use the pool. */
export function PoolWaitingCard() {
  const { t } = useTranslation();
  const mayUsePool = useMayUsePool();
  const summary = useGetPoolSummary({ query: { enabled: mayUsePool } });

  // A failed or slow count is left out: the pool page itself shows errors
  if (!mayUsePool || summary.data === undefined) {
    return null;
  }
  return (
    <Card withBorder radius="md" padding="lg">
      <Group justify="space-between" wrap="nowrap">
        <Group wrap="nowrap">
          <ThemeIcon variant="light" color="grape" size="xl" radius="md">
            <Inbox size={22} />
          </ThemeIcon>
          <div>
            <Text size="sm" c="dimmed">
              {t("home.pool")}
            </Text>
            <Text fw={700} size="xl">
              {summary.data.openCount}
            </Text>
            <Text size="xs" c="dimmed">
              {t("home.poolNote")}
            </Text>
          </div>
        </Group>
        <Anchor component={Link} to="/pool" size="sm">
          {t("home.poolOpen")}
        </Anchor>
      </Group>
    </Card>
  );
}
