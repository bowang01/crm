import { Badge } from "@mantine/core";
import { useTranslation } from "react-i18next";
import type { QuoteResponseStatus } from "../api/generated/model";

const COLORS: Record<QuoteResponseStatus, string> = {
  SENT: "indigo",
  ACCEPTED: "teal",
  DECLINED: "red",
};

export function QuoteStatusBadge({ status }: { status: QuoteResponseStatus }) {
  const { t } = useTranslation();
  return <Badge color={COLORS[status]}>{t(`quote.${status}`)}</Badge>;
}
