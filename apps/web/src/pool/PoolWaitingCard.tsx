import { Anchor, Stack } from "@mantine/core";
import { Inbox } from "lucide-react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";
import { useGetInboxSummary } from "../api/generated/endpoints/inbox-controller/inbox-controller";
import { useGetPoolSummary } from "../api/generated/endpoints/pool-controller/pool-controller";
import { KpiCard } from "../shared/ui/KpiCard";
import { Permission } from "../api/generated/model";
import { useMay } from "../shared/permissions/useMay";

/**
 * Home: how many enquiries wait in the pool, and how many conversations of the shared inbox nobody has linked
 * yet (mail to the business mailbox only goes to the inbox, docs/adr/0018). Only for roles that may use the pool.
 */
export function PoolWaitingCard() {
  const { t } = useTranslation();
  const mayUsePool = useMay()(Permission.USE_POOL);
  const summary = useGetPoolSummary({ query: { enabled: mayUsePool } });
  const unhandled = useGetInboxSummary().data?.unhandledShared ?? 0;

  // A failed or slow count is left out: the pool page itself shows errors
  if (!mayUsePool || summary.data === undefined) {
    return null;
  }
  return (
    <KpiCard
      icon={Inbox}
      color="violet"
      label={t("home.pool")}
      value={summary.data.openCount}
      note={t("home.poolNote")}
      footer={
        <Stack gap={2}>
          <Anchor component={Link} to="/pool" size="sm" fw={500}>
            {t("home.poolOpen")}
          </Anchor>
          {unhandled > 0 && (
            <Anchor component={Link} to="/inbox?list=SHARED" size="sm">
              {t("home.sharedInbox", { count: unhandled })}
            </Anchor>
          )}
        </Stack>
      }
    />
  );
}
