import { Alert, Badge, Button, Group, Loader, Select, Stack, Text, TextInput } from "@mantine/core";
import { useDebouncedValue } from "@mantine/hooks";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { Search } from "lucide-react";
import { DataTable } from "mantine-datatable";
import { fromDesktop, fromLaptop, fromTablet } from "../shared/responsive";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import { useListEnquiryTypes } from "../api/generated/endpoints/enquiry-type-controller/enquiry-type-controller";
import { useClaimPoolEnquiry } from "../api/generated/endpoints/lead-controller/lead-controller";
import { useListLeadSources } from "../api/generated/endpoints/lead-source-controller/lead-source-controller";
import {
  getListPoolEnquiriesQueryKey,
  getGetPoolSummaryQueryKey,
  useDiscardPoolEnquiry,
  useListPoolEnquiries,
} from "../api/generated/endpoints/pool-controller/pool-controller";
import type { ListPoolEnquiriesParams, PoolEnquiryResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { PageHeader } from "../shared/ui/PageHeader";
import { useSelectState } from "../customers/selectState";
import { refreshLeads } from "../leads/leadCache";
import { useFormatDateTime } from "../shared/format";
import { useMayUsePool } from "./useMayUsePool";

const PAGE_SIZE = 20;

/** Enquiries from website forms and platforms that nobody has taken yet, the newest first. */
export function PoolPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const formatDateTime = useFormatDateTime();
  const sessionLoading = useGetSession().isPending;
  const mayUsePool = useMayUsePool();
  const [search, setSearch] = useState("");
  const [q] = useDebouncedValue(search.trim(), 300);
  const [sourceId, setSourceId] = useState<string | null>(null);
  const [enquiryTypeId, setEnquiryTypeId] = useState<string | null>(null);
  const [page, setPage] = useState(1);
  const params: ListPoolEnquiriesParams = {
    page,
    pageSize: PAGE_SIZE,
    ...(q ? { q } : {}),
    ...(sourceId !== null ? { sourceId } : {}),
    ...(enquiryTypeId !== null ? { enquiryTypeId } : {}),
  };
  const enquiries = useListPoolEnquiries(params, { query: { enabled: mayUsePool } });
  const sources = useListLeadSources({ pageSize: 100 });
  const enquiryTypes = useListEnquiryTypes({ pageSize: 100 });
  const selectState = useSelectState();
  const filtered = Boolean(q || sourceId || enquiryTypeId);
  const discard = useDiscardPoolEnquiry({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("pool.discarded") });
        void queryClient.invalidateQueries({ queryKey: getListPoolEnquiriesQueryKey() });
        void queryClient.invalidateQueries({ queryKey: getGetPoolSummaryQueryKey() });
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
        void queryClient.invalidateQueries({ queryKey: getListPoolEnquiriesQueryKey() });
      },
    },
  });
  const refreshPool = () => {
    void queryClient.invalidateQueries({ queryKey: getListPoolEnquiriesQueryKey() });
    void queryClient.invalidateQueries({ queryKey: getGetPoolSummaryQueryKey() });
  };
  // One click: the lead is made for the member from what the enquiry holds
  const claim = useClaimPoolEnquiry({
    mutation: {
      onSuccess: (lead) => {
        notifications.show({ color: "green", message: t("pool.claimed") });
        refreshPool();
        void refreshLeads(queryClient);
        void navigate(`/leads/${lead.id}`);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
        refreshPool();
      },
    },
  });
  const changeFilter =
    <T,>(set: (value: T) => void) =>
    (value: T) => {
      set(value);
      setPage(1);
    };

  // The role is known only when the session has loaded: no error flash on a refresh
  if (sessionLoading) {
    return <Loader size="sm" aria-label={t("common.loading")} />;
  }
  if (!mayUsePool) {
    return <Alert color="yellow">{t("errors.FORBIDDEN")}</Alert>;
  }

  const askToDiscard = (enquiry: PoolEnquiryResponse) => {
    modals.openConfirmModal({
      title: t("pool.discardTitle"),
      children: <Text size="sm">{t("pool.discardText")}</Text>,
      labels: { confirm: t("pool.discard"), cancel: t("common.cancel") },
      confirmProps: { color: "red" },
      onConfirm: () => {
        discard.mutate({ id: enquiry.id, data: { version: enquiry.version } });
      },
    });
  };

  return (
    <Stack gap="lg">
      <PageHeader title={t("pool.title")} description={t("pool.hint")} />
      <Group gap="sm" wrap="wrap">
        <TextInput
          w={{ base: "100%", sm: 320 }}
          leftSection={<Search size={16} />}
          placeholder={t("pool.search")}
          aria-label={t("pool.search")}
          maxLength={100}
          value={search}
          onChange={(event) => {
            setSearch(event.currentTarget.value);
            setPage(1);
          }}
        />
        <Select
          w={{ base: "calc(50% - var(--mantine-spacing-sm) / 2)", sm: 180 }}
          clearable
          placeholder={t("pool.source")}
          aria-label={t("pool.source")}
          value={sourceId}
          onChange={changeFilter(setSourceId)}
          data={(sources.data?.items ?? [])
            .filter((source) => source.kind !== "MANUAL")
            .map((source) => ({ value: source.id, label: source.name }))}
          {...selectState(sources)}
        />
        <Select
          w={{ base: "calc(50% - var(--mantine-spacing-sm) / 2)", sm: 180 }}
          clearable
          placeholder={t("pool.enquiryType")}
          aria-label={t("pool.enquiryType")}
          value={enquiryTypeId}
          onChange={changeFilter(setEnquiryTypeId)}
          data={(enquiryTypes.data?.items ?? []).map((type) => ({
            value: type.id,
            label: type.name,
          }))}
          {...selectState(enquiryTypes)}
        />
        {filtered && (
          <Button
            variant="subtle"
            onClick={() => {
              setSearch("");
              setSourceId(null);
              setEnquiryTypeId(null);
              setPage(1);
            }}
          >
            {t("pool.clearFilters")}
          </Button>
        )}
      </Group>
      {enquiries.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(enquiries.error))}
            <Button size="xs" variant="default" onClick={() => void enquiries.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : (
        <DataTable<PoolEnquiryResponse>
          withTableBorder
          borderRadius="lg"
          minHeight={enquiries.data?.items.length ? undefined : 180}
          fetching={enquiries.isFetching}
          loadingText={t("common.loading")}
          noRecordsText={filtered ? t("pool.noMatch") : t("pool.empty")}
          records={enquiries.data?.items ?? []}
          totalRecords={enquiries.data?.total ?? 0}
          recordsPerPage={PAGE_SIZE}
          page={page}
          onPageChange={setPage}
          columns={[
            {
              accessor: "name",
              title: t("pool.from"),
              render: (enquiry) => (
                <div>
                  <Group gap={6} wrap="nowrap">
                    <Text fw={600} size="sm">
                      {enquiry.name}
                    </Text>
                    {enquiry.privacyNoticeStatus === "PENDING" && (
                      <Badge color="yellow">{t("sources.noticeNeeded")}</Badge>
                    )}
                  </Group>
                  <Text size="xs" c="dimmed">
                    {enquiry.companyName ?? t("pool.noCompany")}
                  </Text>
                </div>
              ),
            },
            {
              accessor: "contact",
              visibleMediaQuery: fromTablet,
              title: t("pool.phone"),
              render: (enquiry) => (
                <div>
                  <Text size="sm">{enquiry.phone}</Text>
                  <Text size="xs" c="dimmed">
                    {enquiry.email}
                  </Text>
                  {(enquiry.consentEmail || enquiry.consentSms) && (
                    <Badge variant="light" color="green">
                      {t("consent.onForm")}
                    </Badge>
                  )}
                </div>
              ),
            },
            {
              accessor: "enquiryType",
              visibleMediaQuery: fromLaptop,
              title: t("pool.enquiryType"),
              render: (enquiry) => enquiry.enquiryType?.name,
            },
            {
              accessor: "message",
              visibleMediaQuery: fromLaptop,
              title: t("pool.message"),
              width: "26%",
              render: (enquiry) => (
                <Text size="sm" lineClamp={3}>
                  {enquiry.message}
                </Text>
              ),
            },
            {
              accessor: "source",
              visibleMediaQuery: fromDesktop,
              title: t("pool.source"),
              render: (enquiry) =>
                [enquiry.source.name, enquiry.sourceDetail].filter(Boolean).join(", "),
            },
            {
              accessor: "receivedAt",
              visibleMediaQuery: fromTablet,
              title: t("pool.received"),
              render: (enquiry) => formatDateTime(enquiry.receivedAt),
            },
            {
              accessor: "actions",
              title: "",
              textAlign: "right",
              render: (enquiry) => (
                <Group gap="xs" justify="flex-end" wrap="nowrap">
                  <Button
                    size="xs"
                    loading={claim.isPending && claim.variables.enquiryId === enquiry.id}
                    disabled={claim.isPending}
                    onClick={() => {
                      claim.mutate({ enquiryId: enquiry.id });
                    }}
                  >
                    {t("pool.claim")}
                  </Button>
                  <Button
                    size="xs"
                    variant="default"
                    onClick={() => {
                      void navigate(`/leads/new?pool=${enquiry.id}`);
                    }}
                  >
                    {t("pool.convertToLead")}
                  </Button>
                  <Button
                    size="xs"
                    variant="subtle"
                    color="red"
                    onClick={() => {
                      askToDiscard(enquiry);
                    }}
                  >
                    {t("pool.discard")}
                  </Button>
                </Group>
              ),
            },
          ]}
        />
      )}
    </Stack>
  );
}
