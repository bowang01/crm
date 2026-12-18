import { Button, Select } from "@mantine/core";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router";
import { phoneMatches, useTime } from "../format";
import { type EnquiryType, type PoolLead, type Source } from "../model";
import { enquiryTypeName, enquiryTypeOptions, sourceName, sourceOptions, useStore } from "../store";
import { PageBody, PageHeader, Person, PhoneLink, RecordList, SearchInput } from "../ui";


export function Pool() {
  const { t } = useTranslation();
  const { pool, contacts } = useStore();
  const time = useTime();
  const [search, setSearch] = useState("");
  const [source, setSource] = useState<Source | null>(null);
  const [type, setType] = useState<EnquiryType | null>(null);

  const term = search.trim().toLowerCase();
  const rows = pool.filter(
    (p) =>
      (!source || p.source === source) &&
      (!type || p.enquiryType === type) &&
      (phoneMatches(p.phone, term) ||
        [p.name, p.companyName, p.message].some((v) => v?.toLowerCase().includes(term))),
  );
  const sourceOf = (p: PoolLead) =>
    [sourceName(p.source), p.sourceDetail].filter(Boolean).join(", ");

  return (
    <>
      <PageHeader title={t("pool.title")} subtitle={t("pool.hint")} />
      <PageBody>
        <RecordList
          toolbar={
            <>
              <SearchInput label={t("pool.search")} value={search} onChange={setSearch} />
              <Select
                clearable
                placeholder={t("common.source")}
                aria-label={t("common.source")}
                value={source}
                onChange={setSource}
                data={sourceOptions("pool")}
              />
              <Select
                clearable
                placeholder={t("enquiryType.label")}
                aria-label={t("enquiryType.label")}
                value={type}
                onChange={setType}
                data={enquiryTypeOptions()}
              />
            </>
          }
          rows={rows}
          empty={t("pool.empty")}
          filtered={Boolean(term || source || type)}
          onClearFilters={() => {
            setSearch("");
            setSource(null);
            setType(null);
          }}
          columns={[
            {
              key: "from",
              title: t("pool.from"),
              render: (p) => (
                <Person
                  name={p.name}
                  to={
                    contacts.some((c) => c.id === p.contactId)
                      ? `/contacts/${p.contactId}`
                      : undefined
                  }
                  sub={p.companyName ?? t("lead.noCompany")}
                />
              ),
            },
            {
              key: "phone",
              title: t("common.phone"),
              render: (p) => <PhoneLink phone={p.phone} />,
              width: 130,
            },
            {
              key: "type",
              title: t("enquiryType.label"),
              render: (p) => enquiryTypeName(p.enquiryType),
            },
            { key: "message", title: t("pool.message"), render: (p) => p.message, width: "26%" },
            { key: "source", title: t("common.source"), render: sourceOf },
            {
              key: "received",
              title: t("pool.received"),
              render: (p) => time.dateTime(p.createdAt),
              sorter: (a, b) => a.createdAt.localeCompare(b.createdAt),
            },
            {
              key: "actions",
              title: "",
              align: "right",
              render: (p) => <CreateLead entry={p} />,
              width: 130,
            },
          ]}
        />
      </PageBody>
    </>
  );
}

function CreateLead({ entry }: { entry: PoolLead }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  return (
    <Button size="xs" variant="light" onClick={() => navigate(`/leads/new?pool=${entry.id}`)}>
      {t("pool.createLead")}
    </Button>
  );
}
