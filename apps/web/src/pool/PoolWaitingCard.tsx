import { Anchor } from "@mantine/core";
import { Inbox } from "lucide-react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";
import { useGetPoolSummary } from "../api/generated/endpoints/pool-controller/pool-controller";
import { KpiCard } from "../shared/ui/KpiCard";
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
    <KpiCard
      icon={Inbox}
      color="violet"
      label={t("home.pool")}
      value={summary.data.openCount}
      note={t("home.poolNote")}
      footer={
        <Anchor component={Link} to="/pool" size="sm" fw={500}>
          {t("home.poolOpen")}
        </Anchor>
      }
    />
  );
}
