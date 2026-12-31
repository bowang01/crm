import { Alert, Badge, Button, Group, Stack, Text } from "@mantine/core";
import { Plus } from "lucide-react";
import { DataTable } from "mantine-datatable";
import { fromTablet } from "../shared/responsive";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";
import { useListCampaigns } from "../api/generated/endpoints/campaign-controller/campaign-controller";
import type { CampaignResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDateTime } from "../shared/format";

const PAGE_SIZE = 20;

export function CampaignList() {
  const { t } = useTranslation();
  const formatDateTime = useFormatDateTime();
  const [page, setPage] = useState(1);
  const campaigns = useListCampaigns({ page, pageSize: PAGE_SIZE });

  return (
    <Stack>
      <Group justify="flex-end">
        <Button component={Link} to="/campaigns/new" leftSection={<Plus size={16} />}>
          {t("campaign.new")}
        </Button>
      </Group>
      {campaigns.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(campaigns.error))}
            <Button size="xs" variant="default" onClick={() => void campaigns.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : (
        <DataTable<CampaignResponse>
          withTableBorder
          borderRadius="lg"
          minHeight={campaigns.data?.items.length ? undefined : 180}
          fetching={campaigns.isFetching}
          loadingText={t("common.loading")}
          noRecordsText={t("campaign.empty")}
          records={campaigns.data?.items ?? []}
          totalRecords={campaigns.data?.total ?? 0}
          recordsPerPage={PAGE_SIZE}
          page={page}
          onPageChange={setPage}
          columns={[
            {
              accessor: "name",
              title: t("campaign.name"),
              render: (campaign) => (
                <Text component={Link} to={`/campaigns/${campaign.id}`} c="blue" fw={500}>
                  {campaign.name}
                </Text>
              ),
            },
            {
              accessor: "status",
              title: t("campaign.status"),
              render: (campaign) => (
                <Badge variant="light">{t(`campaign.statuses.${campaign.status}`)}</Badge>
              ),
            },
            {
              accessor: "repeatEvery",
              visibleMediaQuery: fromTablet,
              title: t("campaign.repeat"),
              render: (campaign) => t(`campaign.repeats.${campaign.repeatEvery}`),
            },
            {
              accessor: "nextSendAt",
              title: t("campaign.nextSend"),
              render: (campaign) =>
                campaign.nextSendAt ? formatDateTime(campaign.nextSendAt) : t("common.notSet"),
            },
          ]}
        />
      )}
    </Stack>
  );
}
