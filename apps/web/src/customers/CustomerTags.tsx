import { Badge, Tooltip } from "@mantine/core";
import { useTranslation } from "react-i18next";
import type { CustomerResponse, CustomerStageResponse } from "../api/generated/model";

/** The status of a customer, or Enquiry only while nobody owns it. */
export function CustomerStatusBadge({ stage }: { stage: CustomerStageResponse | undefined }) {
  const { t } = useTranslation();
  if (stage === undefined) {
    return (
      <Tooltip label={t("customer.enquiryOnlyHint")} multiline w={260}>
        <Badge color="gray" variant="light">
          {t("customer.enquiryOnly")}
        </Badge>
      </Tooltip>
    );
  }
  return (
    <Badge color={stage.color} variant="light">
      {stage.name}
    </Badge>
  );
}

/** Shown only while a notice is needed; the other states are plain text on the detail page. */
export function PrivacyPendingBadge({
  status,
}: {
  status: CustomerResponse["privacyNoticeStatus"];
}) {
  const { t } = useTranslation();
  return status === "PENDING" ? <Badge color="yellow">{t("privacy.PENDING")}</Badge> : null;
}
