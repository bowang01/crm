import { Alert, Button, Group, Text } from "@mantine/core";
import { DataTable, type DataTableSortStatus } from "mantine-datatable";
import { fromDesktop, fromLaptop, fromTablet } from "../shared/responsive";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, useNavigate } from "react-router";
import { useListLeads } from "../api/generated/endpoints/lead-controller/lead-controller";
import type { LeadListItemResponse, ListLeadsParams, ListLeadsSort } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { PrivacyPendingBadge } from "../customers/CustomerTags";
import { useFormatDate, useFormatDay, useFormatMoney } from "../shared/format";
import { LeadStageBadge } from "./LeadStageBadge";

const PAGE_SIZE = 20;
const SORT_BY_COLUMN: Record<string, ListLeadsSort> = {
  name: "NAME",
  stage: "STAGE",
  amount: "AMOUNT",
  expectedCloseDate: "EXPECTED_CLOSE",
  createdAt: "CREATED",
};

export type TableFilter = Omit<ListLeadsParams, "page" | "pageSize" | "sort" | "direction">;

/** Every lead, open and closed, newest first unless sorted otherwise. */
export function LeadTable(props: { filter: TableFilter; filtered: boolean; showOwner: boolean }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const formatMoney = useFormatMoney();
  const formatDay = useFormatDay();
  const formatDate = useFormatDate();
  const [page, setPage] = useState(1);
  const [sortStatus, setSortStatus] = useState<DataTableSortStatus<LeadListItemResponse>>({
    columnAccessor: "createdAt",
    direction: "desc",
  });
  // A new filter starts at the first page
  const filterKey = JSON.stringify(props.filter);
  const [seenFilter, setSeenFilter] = useState(filterKey);
  if (seenFilter !== filterKey) {
    setSeenFilter(filterKey);
    setPage(1);
  }
  const leads = useListLeads({
    ...props.filter,
    page,
    pageSize: PAGE_SIZE,
    sort: SORT_BY_COLUMN[sortStatus.columnAccessor] ?? "CREATED",
    direction: sortStatus.direction === "desc" ? "DESC" : "ASC",
  });

  if (leads.isError) {
    return (
      <Alert color="red">
        <Group justify="space-between">
          {t(apiErrorKey(leads.error))}
          <Button size="xs" variant="default" onClick={() => void leads.refetch()}>
            {t("common.retry")}
          </Button>
        </Group>
      </Alert>
    );
  }
  return (
    <DataTable<LeadListItemResponse>
      withTableBorder
      borderRadius="lg"
      minHeight={leads.data?.items.length ? undefined : 180}
      fetching={leads.isFetching}
      loadingText={t("common.loading")}
      noRecordsText={props.filtered ? t("lead.noMatch") : t("lead.empty")}
      records={leads.data?.items ?? []}
      totalRecords={leads.data?.total ?? 0}
      recordsPerPage={PAGE_SIZE}
      page={page}
      onPageChange={setPage}
      sortStatus={sortStatus}
      onSortStatusChange={(next) => {
        setSortStatus(next);
        setPage(1);
      }}
      onRowClick={({ record }) => {
        void navigate(`/leads/${record.id}`);
      }}
      columns={[
        {
          accessor: "name",
          title: t("lead.job"),
          sortable: true,
          render: (lead) => (
            <div>
              <Text
                component={Link}
                to={`/leads/${lead.id}`}
                fw={600}
                size="sm"
                onClick={(event) => {
                  event.stopPropagation();
                }}
              >
                {lead.name}
              </Text>
              {lead.enquiryType && (
                <Text size="xs" c="dimmed">
                  {lead.enquiryType.name}
                </Text>
              )}
            </div>
          ),
        },
        {
          accessor: "personName",
          visibleMediaQuery: fromTablet,
          title: t("lead.person"),
          render: (lead) => (
            <div>
              <Text size="sm">{lead.personName}</Text>
              <Text size="xs" c="dimmed">
                {lead.companyName ?? t("lead.noCompany")}
              </Text>
            </div>
          ),
        },
        { accessor: "phone", title: t("lead.phone"), visibleMediaQuery: fromLaptop },
        {
          accessor: "stage",
          title: t("lead.stage"),
          sortable: true,
          render: (lead) => (
            <Group gap={4} wrap="nowrap">
              <LeadStageBadge stage={lead.stage} />
              <PrivacyPendingBadge status={lead.privacyNoticeStatus} />
            </Group>
          ),
        },
        {
          accessor: "amount",
          title: t("lead.amount"),
          sortable: true,
          textAlign: "right",
          render: (lead) => (lead.amount === undefined ? "" : formatMoney(lead.amount)),
        },
        {
          accessor: "expectedCloseDate",
          visibleMediaQuery: fromLaptop,
          title: t("lead.closeDate"),
          sortable: true,
          render: (lead) => (lead.expectedCloseDate ? formatDay(lead.expectedCloseDate) : ""),
        },
        {
          accessor: "createdAt",
          visibleMediaQuery: fromDesktop,
          title: t("lead.created"),
          sortable: true,
          render: (lead) => formatDate(lead.createdAt),
        },
        {
          accessor: "owner",
          visibleMediaQuery: fromTablet,
          title: t("lead.owner"),
          hidden: !props.showOwner,
          render: (lead) => lead.owner?.name,
        },
      ]}
    />
  );
}
