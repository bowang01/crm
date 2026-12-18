import { Badge, Button, Group, Select } from "@mantine/core";
import { Plus } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router";
import { phoneMatches } from "../format";
import type { Contact, Source } from "../model";
import { sourceOptions, userName, useStore } from "../store";
import {
  AccountTag,
  ComebackTag,
  EmailLink,
  PageBody,
  PageHeader,
  Person,
  PhoneLink,
  RecordList,
  SearchInput,
} from "../ui";
import { ContactModal } from "./Contacts";

/** Somebody without a lead yet: not a status of the lifecycle. */
const ENQUIRY = "ENQUIRY";

/** Everybody the business knows, in one list. A company is only a detail of a person. */
export function ContactList() {
  const { t } = useTranslation();
  const { contacts, accounts, companyOf, lifecycle, accountComeback, can } = useStore();
  const navigate = useNavigate();
  const [search, setSearch] = useState("");
  const [status, setStatus] = useState<string | null>(null);
  const [source, setSource] = useState<Source | null>(null);
  const [adding, setAdding] = useState(false);

  const accountOf = (c: Contact) => accounts.find((a) => a.id === c.accountId);
  const term = search.trim().toLowerCase();
  const rows = contacts
    .filter(
      (c) =>
        (phoneMatches(c.phone, term) ||
          [c.name, c.email, companyOf(c)].some((v) => v?.toLowerCase().includes(term))) &&
        (!status ||
          (status === ENQUIRY ? !accountOf(c) : accountOf(c)?.status === status)) &&
        (!source || c.source === source),
    )
    .toSorted((a, b) => a.name.localeCompare(b.name));

  const statusOf = (c: Contact) => {
    const account = accountOf(c);
    if (account)
      return (
        <Group gap={4}>
          <AccountTag status={account.status} />
          <ComebackTag value={accountComeback(account.id)} />
        </Group>
      );
    return (
      <Group gap={6} wrap="nowrap">
        <Badge color="gray">{t("contact.enquiryOnly")}</Badge>
        <Button
          size="compact-xs"
          variant="light"
          onClick={() => navigate(`/leads/new?contact=${c.id}`)}
        >
          {t("pool.createLead")}
        </Button>
      </Group>
    );
  };

  return (
    <>
      <PageHeader
        title={t("nav.contacts")}
        actions={
          <Button leftSection={<Plus size={16} />} onClick={() => setAdding(true)}>
            {t("contact.new")}
          </Button>
        }
      />
      <PageBody>
        <RecordList
          rows={rows}
          empty={t("account.noContacts")}
          filtered={Boolean(term || status || source)}
          onClearFilters={() => {
            setSearch("");
            setStatus(null);
            setSource(null);
          }}
          toolbar={
            <>
              <SearchInput label={t("contact.search")} value={search} onChange={setSearch} />
              <Select
                clearable
                placeholder={t("common.status")}
                aria-label={t("common.status")}
                value={status}
                onChange={setStatus}
                data={[
                  ...lifecycle.stages.map((s) => ({ value: s.id, label: s.name })),
                  { value: ENQUIRY, label: t("contact.enquiryOnly") },
                ]}
              />
              <Select
                clearable
                placeholder={t("common.source")}
                aria-label={t("common.source")}
                value={source}
                onChange={setSource}
                data={sourceOptions()}
              />
            </>
          }
          columns={[
            {
              key: "name",
              title: t("common.name"),
              render: (c) => <Person name={c.name} to={`/contacts/${c.id}`} sub={c.title} />,
              sorter: (a, b) => a.name.localeCompare(b.name),
            },
            {
              key: "company",
              title: t("lead.company"),
              render: (c) => companyOf(c),
              sorter: (a, b) => (companyOf(a) ?? "").localeCompare(companyOf(b) ?? ""),
              width: "18%",
            },
            { key: "phone", title: t("common.phone"), render: (c) => <PhoneLink phone={c.phone} /> },
            { key: "email", title: t("common.email"), render: (c) => <EmailLink email={c.email} /> },
            { key: "status", title: t("common.status"), render: statusOf },
            // Somebody who sees only their own customers would see one name here.
            ...(can.scope === "OWN"
              ? []
              : [
                  {
                    key: "owner",
                    title: t("common.owner"),
                    render: (c: Contact) =>
                      c.ownerId ? <Person name={userName(c.ownerId)} size={26} /> : null,
                  },
                ]),
          ]}
        />
      </PageBody>
      {adding && <ContactModal onClose={() => setAdding(false)} />}
    </>
  );
}
