import { Alert, Button, Group, Select, Stack, Text, TextInput } from "@mantine/core";
import { useDebouncedValue } from "@mantine/hooks";
import { Plus, Search } from "lucide-react";
import { DataTable, type DataTableSortStatus } from "mantine-datatable";
import { fromLaptop, fromTablet } from "../shared/responsive";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, useNavigate } from "react-router";
import { useListCustomers } from "../api/generated/endpoints/customer-controller/customer-controller";
import { useListLeadSources } from "../api/generated/endpoints/lead-source-controller/lead-source-controller";
import { useListStages } from "../api/generated/endpoints/lifecycle-stage-controller/lifecycle-stage-controller";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import type {
  CustomerListItemResponse,
  ListCustomersParams,
  ListCustomersSort,
} from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { PageHeader } from "../shared/ui/PageHeader";
import { CustomerModal } from "./CustomerModal";
import { CustomerStatusBadge, PrivacyPendingBadge } from "./CustomerTags";
import { MemberSelect } from "./MemberSelect";
import { useSelectState } from "./selectState";
import { useShowCustomer } from "./useShowCustomer";

const PAGE_SIZE = 20;
/** A status filter value that is not a stage: customers without an owner. */
const ENQUIRY_ONLY = "ENQUIRY_ONLY";
const SORT_BY_COLUMN: Record<string, ListCustomersSort> = {
  name: "NAME",
  companyName: "COMPANY",
  createdAt: "CREATED",
};

/** Everybody the business knows, within the member's access scope, plus every Enquiry only customer. */
export function CustomersPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const showCustomer = useShowCustomer();
  const session = useGetSession().data;
  const role = session?.currentTenant?.role;
  const [search, setSearch] = useState("");
  const [q] = useDebouncedValue(search.trim(), 300);
  const [status, setStatus] = useState<string | null>(null);
  const [sourceId, setSourceId] = useState<string | null>(null);
  const [ownerId, setOwnerId] = useState<string | null>(null);
  const [page, setPage] = useState(1);
  const [adding, setAdding] = useState(false);
  const [sortStatus, setSortStatus] = useState<DataTableSortStatus<CustomerListItemResponse>>({
    columnAccessor: "name",
    direction: "asc",
  });
  // Somebody who sees only their own customers would see one name in the owner column
  const showOwner = role !== undefined && role.scope !== "OWN";

  const params: ListCustomersParams = {
    page,
    pageSize: PAGE_SIZE,
    sort: SORT_BY_COLUMN[sortStatus.columnAccessor] ?? "NAME",
    direction: sortStatus.direction === "desc" ? "DESC" : "ASC",
    ...(q ? { q } : {}),
    ...(status === ENQUIRY_ONLY
      ? { enquiryOnly: true }
      : status !== null
        ? { stageId: status }
        : {}),
    ...(sourceId !== null ? { sourceId } : {}),
    ...(ownerId !== null ? { ownerId } : {}),
  };
  const customers = useListCustomers(params);
  const stages = useListStages({ kind: "CUSTOMER" });
  const sources = useListLeadSources({ pageSize: 100 });
  const selectState = useSelectState();
  const filtered = Boolean(q || status || sourceId || ownerId);
  const changeFilter =
    <T,>(set: (value: T) => void) =>
    (value: T) => {
      set(value);
      setPage(1);
    };

  return (
    <Stack gap="lg">
      <PageHeader
        title={t("nav.customers")}
        actions={
          <Button
            leftSection={<Plus size={16} />}
            onClick={() => {
              setAdding(true);
            }}
          >
            {t("customer.new")}
          </Button>
        }
      />
      <Group gap="sm" wrap="wrap">
        <TextInput
          w={{ base: "100%", sm: 300 }}
          leftSection={<Search size={16} />}
          placeholder={t("customer.search")}
          aria-label={t("customer.search")}
          value={search}
          onChange={(event) => {
            setSearch(event.currentTarget.value);
            setPage(1);
          }}
        />
        <Select
          w={{ base: "calc(50% - var(--mantine-spacing-sm) / 2)", sm: 180 }}
          clearable
          placeholder={t("customer.status")}
          aria-label={t("customer.status")}
          value={status}
          onChange={changeFilter(setStatus)}
          data={[
            ...(stages.data ?? []).map((stage) => ({ value: stage.id, label: stage.name })),
            { value: ENQUIRY_ONLY, label: t("customer.enquiryOnly") },
          ]}
          {...selectState(stages)}
        />
        <Select
          w={{ base: "calc(50% - var(--mantine-spacing-sm) / 2)", sm: 180 }}
          clearable
          placeholder={t("customer.source")}
          aria-label={t("customer.source")}
          value={sourceId}
          onChange={changeFilter(setSourceId)}
          data={(sources.data?.items ?? []).map((source) => ({
            value: source.id,
            label: source.name,
          }))}
          {...selectState(sources)}
        />
        {showOwner && (
          <MemberSelect
            w={{ base: "calc(50% - var(--mantine-spacing-sm) / 2)", sm: 180 }}
            clearable
            placeholder={t("customer.owner")}
            aria-label={t("customer.owner")}
            value={ownerId}
            onChange={changeFilter(setOwnerId)}
          />
        )}
        {filtered && (
          <Button
            variant="subtle"
            onClick={() => {
              setSearch("");
              setStatus(null);
              setSourceId(null);
              setOwnerId(null);
              setPage(1);
            }}
          >
            {t("customer.clearFilters")}
          </Button>
        )}
      </Group>
      {customers.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(customers.error))}
            <Button size="xs" variant="default" onClick={() => void customers.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : (
        <DataTable<CustomerListItemResponse>
          withTableBorder
          borderRadius="lg"
          minHeight={customers.data?.items.length ? undefined : 180}
          fetching={customers.isFetching}
          loadingText={t("common.loading")}
          noRecordsText={filtered ? t("customer.noMatch") : t("customer.empty")}
          records={customers.data?.items ?? []}
          totalRecords={customers.data?.total ?? 0}
          recordsPerPage={PAGE_SIZE}
          page={page}
          onPageChange={setPage}
          sortStatus={sortStatus}
          onSortStatusChange={(next) => {
            setSortStatus(next);
            setPage(1);
          }}
          onRowClick={({ record }) => {
            void navigate(`/customers/${record.id}`);
          }}
          columns={[
            {
              accessor: "name",
              title: t("common.name"),
              sortable: true,
              render: (customer) => (
                <div>
                  <Text
                    component={Link}
                    to={`/customers/${customer.id}`}
                    fw={600}
                    size="sm"
                    onClick={(event) => {
                      event.stopPropagation();
                    }}
                  >
                    {customer.name}
                  </Text>
                  {customer.jobTitle && (
                    <Text size="xs" c="dimmed">
                      {customer.jobTitle}
                    </Text>
                  )}
                </div>
              ),
            },
            {
              accessor: "companyName",
              title: t("customer.company"),
              sortable: true,
              visibleMediaQuery: fromLaptop,
            },
            { accessor: "phone", title: t("customer.phone"), visibleMediaQuery: fromTablet },
            { accessor: "email", title: t("customer.email"), visibleMediaQuery: fromLaptop },
            {
              accessor: "stage",
              title: t("customer.status"),
              render: (customer) => (
                <Group gap={4} wrap="nowrap">
                  <CustomerStatusBadge stage={customer.stage} />
                  <PrivacyPendingBadge status={customer.privacyNoticeStatus} />
                </Group>
              ),
            },
            {
              accessor: "owner",
              visibleMediaQuery: fromTablet,
              title: t("customer.owner"),
              hidden: !showOwner,
              render: (customer) => customer.owner?.name,
            },
          ]}
        />
      )}
      {adding && (
        <CustomerModal
          onClose={() => {
            setAdding(false);
          }}
          onCreated={(created) => {
            showCustomer(created);
          }}
        />
      )}
    </Stack>
  );
}
