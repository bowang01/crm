import { Alert, Button, Group, SegmentedControl, Select, Stack, TextInput } from "@mantine/core";
import { useDebouncedValue } from "@mantine/hooks";
import { Plus, Search } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate, useSearchParams } from "react-router";
import { useListLeadSources } from "../api/generated/endpoints/lead-source-controller/lead-source-controller";
import { useListStages } from "../api/generated/endpoints/lifecycle-stage-controller/lifecycle-stage-controller";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import { apiErrorKey } from "../api/http";
import { PageHeader } from "../shared/ui/PageHeader";
import { MemberSelect } from "../customers/MemberSelect";
import { useSelectState } from "../customers/selectState";
import { LeadBoard } from "./LeadBoard";
import { LeadTable, type TableFilter } from "./LeadTable";

const STATE_FILTERS = ["OPEN", "OPEN_QUOTES", "CLOSED"] as const;

/** Leads within the member's scope: the board by stage (the normal view) or a table with every lead. */
export function LeadsPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const role = useGetSession().data?.currentTenant?.role;
  const [params, setParams] = useSearchParams();
  const board = params.get("view") !== "table";
  const [search, setSearch] = useState("");
  const [q] = useDebouncedValue(search.trim(), 300);
  const [sourceId, setSourceId] = useState<string | null>(null);
  const [ownerId, setOwnerId] = useState<string | null>(null);
  const [stageFilter, setStageFilter] = useState<string | null>(null);
  const sources = useListLeadSources({ pageSize: 100 });
  const stages = useListStages({ kind: "LEAD" });
  const selectState = useSelectState();
  // Somebody who sees only their own leads would see one name in the owner filter
  const showOwner = role !== undefined && role.scope !== "OWN";
  const filtered = Boolean(q || sourceId || ownerId || (!board && stageFilter));

  const tableFilter: TableFilter = {
    ...(q ? { q } : {}),
    ...(sourceId !== null ? { sourceId } : {}),
    ...(ownerId !== null ? { ownerId } : {}),
    ...(stageFilter === "OPEN" ? { state: "OPEN" as const } : {}),
    ...(stageFilter === "OPEN_QUOTES" ? { state: "OPEN" as const, hasQuote: true } : {}),
    ...(stageFilter === "CLOSED" ? { state: "CLOSED" as const } : {}),
    ...(stageFilter !== null && !STATE_FILTERS.some((value) => value === stageFilter)
      ? { stageId: stageFilter }
      : {}),
  };

  return (
    <Stack gap="lg">
      <PageHeader
        title={t("lead.title")}
        actions={
          <Button leftSection={<Plus size={16} />} onClick={() => void navigate("/leads/new")}>
            {t("lead.new")}
          </Button>
        }
      />
      <Group gap="sm" wrap="wrap">
        <TextInput
          w={{ base: "100%", sm: 300 }}
          leftSection={<Search size={16} />}
          placeholder={t("lead.search")}
          aria-label={t("lead.search")}
          value={search}
          onChange={(event) => {
            setSearch(event.currentTarget.value);
          }}
        />
        {!board && (
          <Select
            w={{ base: "calc(50% - var(--mantine-spacing-sm) / 2)", sm: 180 }}
            clearable
            placeholder={t("lead.stage")}
            aria-label={t("lead.stage")}
            value={stageFilter}
            onChange={setStageFilter}
            data={[
              ...STATE_FILTERS.map((value) => ({ value, label: t(`lead.filters.${value}`) })),
              ...(stages.data ?? []).map((stage) => ({ value: stage.id, label: stage.name })),
            ]}
            {...selectState(stages)}
          />
        )}
        <Select
          w={{ base: "calc(50% - var(--mantine-spacing-sm) / 2)", sm: 180 }}
          clearable
          placeholder={t("lead.source")}
          aria-label={t("lead.source")}
          value={sourceId}
          onChange={setSourceId}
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
            placeholder={t("lead.owner")}
            aria-label={t("lead.owner")}
            value={ownerId}
            onChange={setOwnerId}
          />
        )}
        {filtered && (
          <Button
            variant="subtle"
            onClick={() => {
              setSearch("");
              setSourceId(null);
              setOwnerId(null);
              setStageFilter(null);
            }}
          >
            {t("lead.clearFilters")}
          </Button>
        )}
        <SegmentedControl
          ml="auto"
          aria-label={t("lead.view")}
          value={board ? "board" : "table"}
          onChange={(view) => {
            setParams(view === "table" ? { view } : {}, { replace: true });
          }}
          data={[
            { value: "board", label: t("lead.board") },
            { value: "table", label: t("lead.table") },
          ]}
        />
      </Group>
      {stages.isError && <Alert color="red">{t(apiErrorKey(stages.error))}</Alert>}
      {board ? (
        <LeadBoard
          filter={{
            ...(q ? { q } : {}),
            ...(sourceId !== null ? { sourceId } : {}),
            ...(ownerId !== null ? { ownerId } : {}),
          }}
        />
      ) : (
        <LeadTable filter={tableFilter} filtered={filtered} showOwner={showOwner} />
      )}
    </Stack>
  );
}
