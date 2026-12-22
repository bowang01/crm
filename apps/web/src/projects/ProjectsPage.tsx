import { Alert, Button, Group, SegmentedControl, Select, Stack, TextInput } from "@mantine/core";
import { useDebouncedValue } from "@mantine/hooks";
import { Plus, Search } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate, useSearchParams } from "react-router";
import { useListStages } from "../api/generated/endpoints/lifecycle-stage-controller/lifecycle-stage-controller";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import { apiErrorKey } from "../api/http";
import { PageHeader } from "../shared/ui/PageHeader";
import { MemberSelect } from "../customers/MemberSelect";
import { useSelectState } from "../customers/selectState";
import { ProjectBoard } from "./ProjectBoard";
import { NewProjectModal } from "./ProjectModals";
import { ProjectTable, type ProjectTableFilter } from "./ProjectTable";

const STATE_FILTERS = ["UNFINISHED", "COMPLETED"] as const;

/** Projects within the member's scope: the board by status (the normal view) or a table with every project. */
export function ProjectsPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const role = useGetSession().data?.currentTenant?.role;
  const [params, setParams] = useSearchParams();
  const board = params.get("view") !== "table";
  const [search, setSearch] = useState("");
  const [q] = useDebouncedValue(search.trim(), 300);
  const [ownerId, setOwnerId] = useState<string | null>(null);
  const [stageFilter, setStageFilter] = useState<string | null>(null);
  // The New menu in the top bar opens this page with the form
  const adding = params.get("new") === "1";
  const stages = useListStages({ kind: "PROJECT" });
  const selectState = useSelectState();
  // Somebody who sees only their own projects would see one name in the owner filter
  const showOwner = role !== undefined && role.scope !== "OWN";
  const filtered = Boolean(q || ownerId || (!board && stageFilter));

  const tableFilter: ProjectTableFilter = {
    ...(q ? { q } : {}),
    ...(ownerId !== null ? { ownerId } : {}),
    ...(stageFilter === "UNFINISHED" ? { state: "UNFINISHED" as const } : {}),
    ...(stageFilter === "COMPLETED" ? { state: "COMPLETED" as const } : {}),
    ...(stageFilter !== null && !STATE_FILTERS.some((value) => value === stageFilter)
      ? { stageId: stageFilter }
      : {}),
  };

  return (
    <Stack gap="lg">
      <PageHeader
        title={t("project.title")}
        actions={
          <Button
            leftSection={<Plus size={16} />}
            onClick={() => {
              setParams({ ...Object.fromEntries(params), new: "1" }, { replace: true });
            }}
          >
            {t("project.new")}
          </Button>
        }
      />
      <Group gap="sm" wrap="wrap">
        <TextInput
          w={{ base: "100%", sm: 300 }}
          leftSection={<Search size={16} />}
          placeholder={t("project.search")}
          aria-label={t("project.search")}
          value={search}
          onChange={(event) => {
            setSearch(event.currentTarget.value);
          }}
        />
        {!board && (
          <Select
            w={{ base: "calc(50% - var(--mantine-spacing-sm) / 2)", sm: 180 }}
            clearable
            placeholder={t("project.stage")}
            aria-label={t("project.stage")}
            value={stageFilter}
            onChange={setStageFilter}
            data={[
              ...STATE_FILTERS.map((value) => ({ value, label: t(`project.filters.${value}`) })),
              ...(stages.data ?? []).map((stage) => ({ value: stage.id, label: stage.name })),
            ]}
            {...selectState(stages)}
          />
        )}
        {showOwner && (
          <MemberSelect
            w={{ base: "calc(50% - var(--mantine-spacing-sm) / 2)", sm: 180 }}
            clearable
            placeholder={t("project.owner")}
            aria-label={t("project.owner")}
            value={ownerId}
            onChange={setOwnerId}
          />
        )}
        {filtered && (
          <Button
            variant="subtle"
            onClick={() => {
              setSearch("");
              setOwnerId(null);
              setStageFilter(null);
            }}
          >
            {t("project.clearFilters")}
          </Button>
        )}
        <SegmentedControl
          ml="auto"
          aria-label={t("project.view")}
          value={board ? "board" : "table"}
          onChange={(view) => {
            setParams(view === "table" ? { view } : {}, { replace: true });
          }}
          data={[
            { value: "board", label: t("project.board") },
            { value: "table", label: t("project.table") },
          ]}
        />
      </Group>
      {stages.isError && <Alert color="red">{t(apiErrorKey(stages.error))}</Alert>}
      {board ? (
        <ProjectBoard filter={{ ...(q ? { q } : {}), ...(ownerId !== null ? { ownerId } : {}) }} />
      ) : (
        <ProjectTable filter={tableFilter} filtered={filtered} showOwner={showOwner} />
      )}
      {adding && (
        <NewProjectModal
          onClose={() => {
            setParams(Object.fromEntries([...params].filter(([key]) => key !== "new")), {
              replace: true,
            });
          }}
          onCreated={(project) => {
            void navigate(`/projects/${project.id}`);
          }}
        />
      )}
    </Stack>
  );
}
