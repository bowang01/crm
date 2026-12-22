import { Alert, Badge, Stack, Text, Title } from "@mantine/core";
import { DataTable } from "mantine-datatable";
import { fromTablet } from "../shared/responsive";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useListCampaignRecipients } from "../api/generated/endpoints/campaign-controller/campaign-controller";
import type { CampaignRecipientResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDateTime } from "../shared/format";

const PAGE_SIZE = 20;

export function CampaignRecipients({ id }: { id: string }) {
  const { t } = useTranslation();
  const formatDateTime = useFormatDateTime();
  const [page, setPage] = useState(1);
  const recipients = useListCampaignRecipients(
    id,
    { page, pageSize: PAGE_SIZE },
    { query: { refetchInterval: 15_000 } },
  );
  if (recipients.isError) return <Alert color="red">{t(apiErrorKey(recipients.error))}</Alert>;

  return (
    <Stack gap="xs">
      <Title order={3}>{t("campaign.recipients")}</Title>
      <DataTable<CampaignRecipientResponse>
        withTableBorder
        borderRadius="lg"
        minHeight={recipients.data?.items.length ? undefined : 180}
        fetching={recipients.isPending}
        loadingText={t("common.loading")}
        noRecordsText={t("campaign.noRecipients")}
        records={recipients.data?.items ?? []}
        totalRecords={recipients.data?.total ?? 0}
        recordsPerPage={PAGE_SIZE}
        page={page}
        onPageChange={setPage}
        columns={[
          {
            accessor: "address",
            title: t("campaign.recipient"),
            render: (row) => row.address ?? t("common.notSet"),
          },
          {
            accessor: "sendAt",
            visibleMediaQuery: fromTablet,
            title: t("campaign.sendTime"),
            render: (row) => formatDateTime(row.sendAt),
          },
          {
            accessor: "status",
            title: t("campaign.status"),
            render: (row) => (
              <Stack gap={2}>
                <div>
                  <Badge variant="light">{t(`campaign.delivery.${row.status}`)}</Badge>
                </div>
                {row.errorCode && <FailureReason code={row.errorCode} />}
              </Stack>
            ),
          },
        ]}
      />
    </Stack>
  );
}

function FailureReason({ code }: { code: string }) {
  const { t } = useTranslation();
  const reason =
    code === "DAILY_LIMIT"
      ? "campaign.dailyLimit"
      : code === "NO_LONGER_ELIGIBLE"
        ? "campaign.noLongerEligible"
        : code === "DELIVERY_UNKNOWN"
          ? "campaign.deliveryUnknown"
          : code === "CAMPAIGN_PAUSED"
            ? "campaign.sendPaused"
            : code === "CAMPAIGN_CONTACT_REQUIRED"
              ? "errors.CAMPAIGN_CONTACT_REQUIRED"
              : code === "CAMPAIGN_SENDER_UNAVAILABLE"
                ? "errors.CAMPAIGN_SENDER_UNAVAILABLE"
                : code === "BOUNCE" || code === "PROVIDER_REJECTED"
                  ? "campaign.providerRejected"
                  : "errors.UNKNOWN";
  return (
    <Text size="xs" c="dimmed">
      {t(reason)}
    </Text>
  );
}
