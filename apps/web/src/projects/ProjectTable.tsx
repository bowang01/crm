import { Alert, Button, Group, Text } from "@mantine/core";
import { DataTable, type DataTableSortStatus } from "mantine-datatable";
import { fromDesktop, fromLaptop, fromTablet } from "../shared/responsive";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, useNavigate } from "react-router";
import { useListProjects } from "../api/generated/endpoints/project-controller/project-controller";
import type {
  ListProjectsParams,
  ListProjectsSort,
  ProjectListItemResponse,
} from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDate, useFormatDay, useFormatMoney } from "../shared/format";
import { ProjectStageBadge } from "./ProjectStageBadge";

const PAGE_SIZE = 20;
const SORT_BY_COLUMN: Record<string, ListProjectsSort> = {
  name: "NAME",
  stage: "STAGE",
  amount: "AMOUNT",
  dueDate: "DUE",
  createdAt: "CREATED",
};

export type ProjectTableFilter = Omit<
  ListProjectsParams,
  "page" | "pageSize" | "sort" | "direction"
>;

/** Every project, unfinished and completed, newest first unless sorted otherwise. */
export function ProjectTable(props: {
  filter: ProjectTableFilter;
  filtered: boolean;
  showOwner: boolean;
}) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const formatMoney = useFormatMoney();
  const formatDay = useFormatDay();
  const formatDate = useFormatDate();
  const [page, setPage] = useState(1);
  const [sortStatus, setSortStatus] = useState<DataTableSortStatus<ProjectListItemResponse>>({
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
  const projects = useListProjects({
    ...props.filter,
    page,
    pageSize: PAGE_SIZE,
    sort: SORT_BY_COLUMN[sortStatus.columnAccessor] ?? "CREATED",
    direction: sortStatus.direction === "desc" ? "DESC" : "ASC",
  });

  if (projects.isError) {
    return (
      <Alert color="red">
        <Group justify="space-between">
          {t(apiErrorKey(projects.error))}
          <Button size="xs" variant="default" onClick={() => void projects.refetch()}>
            {t("common.retry")}
          </Button>
        </Group>
      </Alert>
    );
  }
  return (
    <DataTable<ProjectListItemResponse>
      withTableBorder
      borderRadius="lg"
      minHeight={projects.data?.items.length ? undefined : 180}
      fetching={projects.isFetching}
      loadingText={t("common.loading")}
      noRecordsText={props.filtered ? t("project.noMatch") : t("project.empty")}
      records={projects.data?.items ?? []}
      totalRecords={projects.data?.total ?? 0}
      recordsPerPage={PAGE_SIZE}
      page={page}
      onPageChange={setPage}
      sortStatus={sortStatus}
      onSortStatusChange={(next) => {
        setSortStatus(next);
        setPage(1);
      }}
      onRowClick={({ record }) => {
        void navigate(`/projects/${record.id}`);
      }}
      columns={[
        {
          accessor: "name",
          title: t("project.job"),
          sortable: true,
          render: (project) => (
            <div>
              <Text
                component={Link}
                to={`/projects/${project.id}`}
                fw={600}
                size="sm"
                onClick={(event) => {
                  event.stopPropagation();
                }}
              >
                {project.name}
              </Text>
              {project.enquiryType && (
                <Text size="xs" c="dimmed">
                  {project.enquiryType.name}
                </Text>
              )}
            </div>
          ),
        },
        {
          accessor: "customer",
          visibleMediaQuery: fromTablet,
          title: t("project.customer"),
          render: (project) => project.customer?.name,
        },
        {
          accessor: "stage",
          title: t("project.stage"),
          sortable: true,
          render: (project) => <ProjectStageBadge stage={project.stage} />,
        },
        {
          accessor: "amount",
          visibleMediaQuery: fromTablet,
          title: t("project.amount"),
          sortable: true,
          textAlign: "right",
          render: (project) => (project.amount === undefined ? "" : formatMoney(project.amount)),
        },
        {
          accessor: "dueDate",
          visibleMediaQuery: fromLaptop,
          title: t("project.dueDate"),
          sortable: true,
          render: (project) => (project.dueDate ? formatDay(project.dueDate) : ""),
        },
        {
          accessor: "createdAt",
          visibleMediaQuery: fromDesktop,
          title: t("project.created"),
          sortable: true,
          render: (project) => formatDate(project.createdAt),
        },
        {
          accessor: "owner",
          visibleMediaQuery: fromTablet,
          title: t("project.owner"),
          hidden: !props.showOwner,
          render: (project) => project.owner?.name,
        },
      ]}
    />
  );
}
