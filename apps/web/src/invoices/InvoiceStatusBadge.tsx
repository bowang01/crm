import { Badge, Group } from "@mantine/core";
import { useTranslation } from "react-i18next";
import type { InvoiceResponse } from "../api/generated/model";

const STATUS_COLORS: Record<InvoiceResponse["status"], string> = {
  CREATING: "gray",
  FAILED: "red",
  DRAFT: "gray",
  SUBMITTED: "blue",
  AUTHORISED: "blue",
  PAID: "green",
  VOIDED: "gray",
  DELETED: "gray",
};

/** The status of an invoice, and that it is overdue. */
export function InvoiceStatusBadge({ invoice }: { invoice: InvoiceResponse }) {
  const { t } = useTranslation();
  return (
    <Group gap="xs" component="span">
      <Badge size="xs" variant="light" color={STATUS_COLORS[invoice.status]}>
        {t(`invoice.status.${invoice.status}`)}
      </Badge>
      {invoice.overdue && (
        <Badge size="xs" color="red">
          {t("invoice.overdue")}
        </Badge>
      )}
    </Group>
  );
}
