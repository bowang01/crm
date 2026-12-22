import { ActionIcon, Alert, Button, Group, Loader, Stack, Tabs, Text } from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { Pencil, Plus, Trash2 } from "lucide-react";
import { DataTable } from "mantine-datatable";
import { fromLaptop, fromTablet } from "../shared/responsive";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useSearchParams } from "react-router";
import { useListEnquiryTypes } from "../api/generated/endpoints/enquiry-type-controller/enquiry-type-controller";
import { useListLeadSources } from "../api/generated/endpoints/lead-source-controller/lead-source-controller";
import { useListStages } from "../api/generated/endpoints/lifecycle-stage-controller/lifecycle-stage-controller";
import {
  getListSegmentsQueryKey,
  useDeleteSegment,
  useListSegments,
} from "../api/generated/endpoints/segment-controller/segment-controller";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import type { SegmentResponse, SegmentRuleResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { CampaignList } from "./CampaignList";
import { SegmentModal } from "./SegmentModal";
import { useMayUseCampaigns } from "./useMayUseCampaigns";

const PAGE_SIZE = 20;

export function CampaignsPage() {
  const { t } = useTranslation();
  const sessionLoading = useGetSession().isPending;
  const mayUseCampaigns = useMayUseCampaigns();
  const [search, setSearch] = useSearchParams();
  if (sessionLoading) return <Loader size="sm" aria-label={t("common.loading")} />;
  if (!mayUseCampaigns) return <Alert color="yellow">{t("errors.FORBIDDEN")}</Alert>;

  return (
    <Tabs
      value={search.get("tab") === "segments" ? "segments" : "campaigns"}
      onChange={(value) => {
        setSearch(value === "segments" ? { tab: "segments" } : {});
      }}
      keepMounted={false}
    >
      <Tabs.List mb="md">
        <Tabs.Tab value="campaigns">{t("nav.campaigns")}</Tabs.Tab>
        <Tabs.Tab value="segments">{t("segment.title")}</Tabs.Tab>
      </Tabs.List>
      <Tabs.Panel value="campaigns">
        <CampaignList />
      </Tabs.Panel>
      <Tabs.Panel value="segments">
        <SegmentsPanel />
      </Tabs.Panel>
    </Tabs>
  );
}

function SegmentsPanel() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [page, setPage] = useState(1);
  // null closes the modal, "new" adds a segment
  const [editing, setEditing] = useState<SegmentResponse | "new" | null>(null);
  const segments = useListSegments({ page, pageSize: PAGE_SIZE });
  const ruleText = useRuleText();
  const remove = useDeleteSegment({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("segment.deleted") });
        void queryClient.invalidateQueries({ queryKey: getListSegmentsQueryKey() });
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });

  const askToDelete = (segment: SegmentResponse) => {
    modals.openConfirmModal({
      title: t("segment.deleteTitle", { name: segment.name }),
      children: <Text size="sm">{t("segment.deleteText")}</Text>,
      labels: { confirm: t("common.delete"), cancel: t("common.cancel") },
      confirmProps: { color: "red" },
      onConfirm: () => {
        remove.mutate({ id: segment.id });
      },
    });
  };

  return (
    <Stack gap="md">
      <Group justify="space-between" align="flex-start">
        <div>
          <Text size="sm" c="dimmed">
            {t("segment.hint")}
          </Text>
        </div>
        <Button
          leftSection={<Plus size={16} />}
          onClick={() => {
            setEditing("new");
          }}
        >
          {t("segment.new")}
        </Button>
      </Group>
      {segments.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(segments.error))}
            <Button size="xs" variant="default" onClick={() => void segments.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : (
        <DataTable<SegmentResponse>
          withTableBorder
          borderRadius="lg"
          minHeight={segments.data?.items.length ? undefined : 180}
          fetching={segments.isFetching}
          loadingText={t("common.loading")}
          noRecordsText={t("segment.empty")}
          records={segments.data?.items ?? []}
          totalRecords={segments.data?.total ?? 0}
          recordsPerPage={PAGE_SIZE}
          page={page}
          onPageChange={setPage}
          columns={[
            { accessor: "name", title: t("segment.name") },
            {
              accessor: "rule",
              visibleMediaQuery: fromLaptop,
              title: t("segment.rules"),
              render: (segment) => ruleText(segment.rule),
            },
            {
              accessor: "audience.matched",
              visibleMediaQuery: fromTablet,
              title: t("segment.matches"),
              render: (segment) => segment.audience.matched,
            },
            {
              accessor: "audience.receiving",
              visibleMediaQuery: fromTablet,
              title: t("segment.byEmail"),
              render: (segment) => segment.audience.receiving,
            },
            {
              accessor: "actions",
              title: "",
              textAlign: "right",
              render: (segment) => (
                <Group gap="xs" justify="flex-end" wrap="nowrap">
                  <ActionIcon
                    variant="subtle"
                    aria-label={t("common.edit")}
                    onClick={() => {
                      setEditing(segment);
                    }}
                  >
                    <Pencil size={16} />
                  </ActionIcon>
                  <ActionIcon
                    variant="subtle"
                    color="red"
                    aria-label={t("common.delete")}
                    onClick={() => {
                      askToDelete(segment);
                    }}
                  >
                    <Trash2 size={16} />
                  </ActionIcon>
                </Group>
              ),
            },
          ]}
        />
      )}
      {editing !== null && (
        <SegmentModal
          {...(editing === "new" ? {} : { segment: editing })}
          onClose={() => {
            setEditing(null);
          }}
        />
      )}
    </Stack>
  );
}

/** A rule in words, such as "Customers, Prospect, Auckland". */
function useRuleText() {
  const { t } = useTranslation();
  const stages = useListStages({ kind: "CUSTOMER" }).data ?? [];
  const sources = useListLeadSources({ pageSize: 100 }).data?.items ?? [];
  const enquiryTypes = useListEnquiryTypes({ pageSize: 100 }).data?.items ?? [];
  const nameOf = (rows: { id: string; name: string }[], id: string | undefined) =>
    id === undefined ? undefined : (rows.find((row) => row.id === id)?.name ?? t("common.notSet"));
  return (rule: SegmentRuleResponse) =>
    [
      t(`segment.audiences.${rule.who}`),
      nameOf(stages, rule.stageId),
      rule.completed &&
        t("segment.completedWhen", { when: t(`segment.periods.${rule.completed}`) }),
      rule.since && t("segment.sinceWhen", { when: t(`segment.periods.${rule.since}`) }),
      nameOf(sources, rule.sourceId),
      nameOf(enquiryTypes, rule.enquiryTypeId),
      rule.city,
    ]
      .filter(Boolean)
      .join(", ");
}
