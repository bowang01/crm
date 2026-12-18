import { Button, Group, SegmentedControl, Select } from "@mantine/core";
import { Plus } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate, useSearchParams } from "react-router";
import { formatDay, formatMoney, phoneMatches, useTime } from "../format";
import { isClosedStage, type Lead, type Source, type Stage } from "../model";
import { enquiryTypeName, sourceOptions, userName, useStore } from "../store";
import {
  ComebackTag,
  Muted,
  PageBody,
  PageHeader,
  Person,
  PhoneLink,
  RecordList,
  SearchInput,
  StageTag,
  TextLink,
} from "../ui";
import { LeadBoard } from "./LeadBoard";

const EXTRA_FILTERS = ["OPEN", "OPEN_QUOTES", "WON_THIS_MONTH"] as const;
type StageFilter = Stage | (typeof EXTRA_FILTERS)[number];

export function LeadList() {
  const { t } = useTranslation();
  const { leads, leadStages, leadComeback, companyOf, can, pageState } = useStore();
  const time = useTime();
  const navigate = useNavigate();
  const [search, setSearch] = useState("");
  // In the address, so the home page can link to one stage.
  const [params, setParams] = useSearchParams();
  // The board is the normal view; a link to one stage opens the table.
  const board = params.get("view") !== "table" && !params.get("stage");
  // The columns of the board are the stages, so it has no stage filter.
  const stage = board
    ? undefined
    : [...EXTRA_FILTERS, ...leadStages.map((s) => s.id)].find((s) => s === params.get("stage"));
  const setStage = (value?: StageFilter | null) =>
    setParams({ view: "table", ...(value && { stage: value }) }, { replace: true });
  const [source, setSource] = useState<Source | null>(null);

  const orderOf = (l: Lead) => leadStages.findIndex((s) => s.id === l.stage);
  const inStage = (l: Lead) => {
    if (!stage) return true;
    if (stage === "OPEN") return !isClosedStage(l.stage);
    if (stage === "OPEN_QUOTES") return !isClosedStage(l.stage) && l.amount !== undefined;
    if (stage === "WON_THIS_MONTH")
      return l.stage === "WON" && l.closedAt !== undefined && time.isThisMonth(l.closedAt);
    return l.stage === stage;
  };
  const term = search.trim().toLowerCase();
  const rows = leads.filter(
    (l) =>
      inStage(l) &&
      (!source || l.source === source) &&
      (phoneMatches(l.phone, term) ||
        [l.projectName, l.name, companyOf(l), l.email].some((v) =>
          v?.toLowerCase().includes(term),
        )),
  );
  const openValue = rows
    .filter((l) => !isClosedStage(l.stage))
    .reduce((sum, l) => sum + (l.amount ?? 0), 0);

  const filters = (
    <>
      <SearchInput label={t("lead.search")} value={search} onChange={setSearch} />
      {!board && (
        <Select
          clearable
          placeholder={t("lead.stage")}
          aria-label={t("lead.stage")}
          value={stage ?? null}
          onChange={setStage}
          data={[
            ...EXTRA_FILTERS.map((value) => ({ value, label: t(`lead.filters.${value}`) })),
            ...leadStages.map((s) => ({ value: s.id, label: s.name })),
          ]}
        />
      )}
      <Select
        clearable
        placeholder={t("common.source")}
        aria-label={t("common.source")}
        value={source}
        onChange={setSource}
        data={sourceOptions()}
      />
      <SegmentedControl
        className="view-switch"
        aria-label={t("lead.view")}
        value={board ? "board" : "table"}
        onChange={(view) => setParams(view === "table" ? { view } : {}, { replace: true })}
        data={[
          { value: "board", label: t("lead.board") },
          { value: "table", label: t("lead.table") },
        ]}
      />
    </>
  );

  return (
    <>
      <PageHeader
        title={t("lead.title")}
        subtitle={
          openValue > 0 &&
          pageState === "normal" &&
          t("lead.openValue", { amount: formatMoney(openValue) })
        }
        actions={
          <Button leftSection={<Plus size={16} />} onClick={() => navigate("/leads/new")}>
            {t("lead.new")}
          </Button>
        }
      />
      <PageBody>
        {board ? (
          <>
            <div className="filters">{filters}</div>
            <LeadBoard rows={pageState === "empty" ? [] : rows} />
          </>
        ) : (
          <RecordList
            rows={rows}
            toolbar={filters}
            empty={t("lead.empty")}
            filtered={Boolean(term || stage || source)}
            onClearFilters={() => {
              setSearch("");
              setStage(undefined);
              setSource(null);
            }}
            columns={[
              {
                key: "project",
                title: t("project.one"),
                render: (l) => (
                  <>
                    <TextLink to={`/leads/${l.id}`}>{l.projectName}</TextLink>
                    {l.enquiryType && (
                      <div>
                        <Muted>{enquiryTypeName(l.enquiryType)}</Muted>
                      </div>
                    )}
                  </>
                ),
                sorter: (a, b) => a.projectName.localeCompare(b.projectName),
                width: "25%",
              },
              {
                key: "contact",
                title: t("win.contact"),
                render: (l) => <Person name={l.name} sub={companyOf(l) ?? t("lead.noCompany")} />,
                sorter: (a, b) => a.name.localeCompare(b.name),
                width: "20%",
              },
              {
                key: "phone",
                title: t("common.phone"),
                render: (l) => <PhoneLink phone={l.phone} />,
              },
              {
                key: "stage",
                title: t("lead.stage"),
                render: (l) => (
                  <Group gap={4}>
                    <StageTag stage={l.stage} />
                    <ComebackTag value={leadComeback(l)} />
                  </Group>
                ),
                sorter: (a, b) => orderOf(a) - orderOf(b),
              },
              {
                key: "amount",
                title: t("lead.amount"),
                align: "right",
                render: (l) =>
                  l.amount !== undefined && (
                    <strong className="number">{formatMoney(l.amount)}</strong>
                  ),
                sorter: (a, b) => (a.amount ?? -1) - (b.amount ?? -1),
              },
              {
                key: "close",
                title: t("lead.closeDate"),
                render: (l) => l.expectedCloseDate && formatDay(l.expectedCloseDate),
                sorter: (a, b) =>
                  (a.expectedCloseDate ?? "").localeCompare(b.expectedCloseDate ?? ""),
              },
              {
                key: "created",
                title: t("common.created"),
                render: (l) => time.date(l.createdAt),
                sorter: (a, b) => a.createdAt.localeCompare(b.createdAt),
              },
              // For who sees only their own records the column would repeat one name.
              ...(can.scope === "OWN"
                ? []
                : [
                    {
                      key: "owner",
                      title: t("common.owner"),
                      render: (l: Lead) => <Person name={userName(l.ownerId)} size={26} />,
                    },
                  ]),
            ]}
          />
        )}
      </PageBody>
    </>
  );
}
