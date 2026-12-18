import { Badge, Button, Input, SegmentedControl, Select, Text, TextInput } from "@mantine/core";
import { useForm } from "@mantine/form";
import { Plus } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router";
import { FormModal, opt, useRules } from "../forms";
import { useTime } from "../format";
import {
  AUDIENCES,
  type Campaign,
  type Comeback,
  COMEBACKS,
  type EnquiryType,
  type Period,
  PERIODS,
  type SegmentRule,
  type Source,
} from "../model";
import { enquiryTypeName, enquiryTypeOptions, sourceName, sourceOptions, userName, useStore } from "../store";
import { toast } from "../toast";
import {
  CampaignTag,
  PageBody,
  PageHeader,
  PageTabs,
  Person,
  RecordList,
  SearchInput,
  TextLink,
} from "../ui";

/** The groups, in the same words as the customer list. */
function useWhoName() {
  const { t } = useTranslation();
  return (who: SegmentRule["who"]) =>
    who === "CUSTOMERS"
      ? t("customers.title")
      : who === "EVERYONE"
        ? t("campaign.everyone")
        : t("contact.enquiryOnly");
}

/** A segment rule in words, such as "Customers, Prospect, Auckland". */
export function useRuleText() {
  const { t } = useTranslation();
  const { lifecycle } = useStore();
  const whoName = useWhoName();
  return (rule: SegmentRule) =>
    [
      whoName(rule.who),
      lifecycle.stages.find((s) => s.id === rule.accountStatus)?.name,
      rule.comeback && t(`comeback.${rule.comeback}`),
      rule.completed &&
        t("campaign.completedWhen", { when: t(`campaign.periods.${rule.completed}`) }),
      rule.since && t("campaign.sinceWhen", { when: t(`campaign.periods.${rule.since}`) }),
      rule.source && sourceName(rule.source),
      rule.enquiryType && enquiryTypeName(rule.enquiryType),
      rule.city,
    ]
      .filter(Boolean)
      .join(", ");
}

export function Campaigns() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const [tab, setTab] = useState("campaigns");
  const [creating, setCreating] = useState(false);

  return (
    <>
      <PageHeader
        title={t("campaign.title")}
        actions={
          <Button
            leftSection={<Plus size={16} />}
            onClick={() => (tab === "segments" ? setCreating(true) : navigate("/campaigns/new"))}
          >
            {tab === "segments" ? t("campaign.newSegment") : t("campaign.new")}
          </Button>
        }
      />
      <PageBody>
        <PageTabs
          value={tab}
          onChange={setTab}
          items={[
            { key: "campaigns", label: t("campaign.title"), children: <CampaignTable /> },
            { key: "segments", label: t("campaign.segments"), children: <SegmentTable /> },
          ]}
        />
      </PageBody>
      {creating && <SegmentModal onClose={() => setCreating(false)} />}
    </>
  );
}

function CampaignTable() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const { campaigns, segments, audience, setCampaignStatus } = useStore();
  const time = useTime();
  const [search, setSearch] = useState("");

  const term = search.trim().toLowerCase();
  const rows = campaigns.filter((c) => c.name.toLowerCase().includes(term));
  const segmentOf = (c: Campaign) => segments.find((s) => s.id === c.segmentId);
  const recipients = (c: Campaign) => {
    const rule = segmentOf(c)?.rule;
    return c.sentCount ?? (rule && audience(rule, c.ownerId)[c.channel].receiving);
  };
  const when = (c: Campaign) =>
    c.sendAt && `${time.dateTime(c.sendAt)}, ${t(`campaign.${c.repeat}`)}`;
  const toggle = (c: Campaign) =>
    (c.status === "SCHEDULED" || c.status === "PAUSED") && (
      <Button
        size="xs"
        variant="default"
        onClick={() => {
          const missed = c.repeat === "ONCE" && c.sendAt && c.sendAt < new Date().toISOString();
          if (c.status === "PAUSED" && missed) {
            toast.warning(t("campaign.missed"));
            navigate(`/campaigns/${c.id}`);
            return;
          }
          setCampaignStatus(c.id, c.status === "PAUSED" ? "SCHEDULED" : "PAUSED");
        }}
      >
        {c.status === "PAUSED" ? t("campaign.resume") : t("campaign.pause")}
      </Button>
    );

  return (
    <>
      <RecordList
        toolbar={<SearchInput label={t("campaign.search")} value={search} onChange={setSearch} />}
        rows={rows}
        empty={t("campaign.empty")}
        filtered={Boolean(term)}
        onClearFilters={() => setSearch("")}
        columns={[
          {
            key: "name",
            title: t("common.name"),
            render: (c) => <TextLink to={`/campaigns/${c.id}`}>{c.name}</TextLink>,
            width: "24%",
          },
          {
            key: "status",
            title: t("common.status"),
            render: (c) => <CampaignTag status={c.status} />,
          },
          {
            key: "channel",
            title: t("campaign.channel"),
            render: (c) => (
              <Badge color={c.channel === "EMAIL" ? "indigo" : "teal"}>
                {t(`campaign.${c.channel}`)}
              </Badge>
            ),
          },
          { key: "segment", title: t("campaign.segment"), render: (c) => segmentOf(c)?.name },
          {
            key: "recipients",
            title: t("campaign.recipients"),
            align: "right",
            render: (c) => recipients(c),
          },
          { key: "sendAt", title: t("campaign.sendAt"), render: (c) => when(c) },
          {
            key: "owner",
            title: t("common.owner"),
            render: (c) => <Person name={userName(c.ownerId)} size={26} />,
          },
          { key: "actions", title: "", align: "right", render: (c) => toggle(c) },
        ]}
      />
    </>
  );
}

function SegmentTable() {
  const { t } = useTranslation();
  const { segments, audience, me } = useStore();
  const ruleText = useRuleText();
  const countOf = (rule: SegmentRule) => audience(rule, me.userId);

  return (
    <>
      <p className="hint">{t("campaign.segmentHint")}</p>
      <RecordList
        rows={segments}
        empty={t("campaign.noSegments")}
        filtered={false}
        onClearFilters={() => undefined}
        columns={[
          { key: "name", title: t("common.name"), render: (s) => <strong>{s.name}</strong> },
          { key: "rules", title: t("campaign.rules"), render: (s) => ruleText(s.rule) },
          {
            key: "matches",
            title: t("campaign.matches"),
            align: "right",
            render: (s) => countOf(s.rule).matched,
          },
          {
            key: "email",
            title: t("campaign.by_EMAIL"),
            align: "right",
            render: (s) => countOf(s.rule).EMAIL.receiving,
          },
          {
            key: "sms",
            title: t("campaign.by_SMS"),
            align: "right",
            render: (s) => countOf(s.rule).SMS.receiving,
          },
        ]}
      />
    </>
  );
}

export function SegmentModal(props: {
  /** Counts follow the scope of the campaign owner. */
  ownerId?: string;
  onClose: () => void;
  onCreated?: (id: string) => void;
}) {
  const { t } = useTranslation();
  const { accounts, audience, createSegment, lifecycle, me } = useStore();
  const whoName = useWhoName();
  const rules = useRules();
  const form = useForm({
    initialValues: {
      name: "",
      who: "CUSTOMERS" as SegmentRule["who"],
      accountStatus: null as string | null,
      comeback: null as Comeback | null,
      completed: null as Period | null,
      since: null as Period | null,
      source: null as Source | null,
      enquiryType: null as EnquiryType | null,
      city: null as string | null,
    },
    validate: { name: rules.required },
  });

  const { name: _, who, accountStatus, comeback, completed, ...rest } = form.values;
  const forCustomers = who === "CUSTOMERS";
  const rule: SegmentRule = {
    who,
    ...(forCustomers && {
      accountStatus: opt(accountStatus),
      comeback: opt(comeback),
      completed: opt(completed),
    }),
    since: opt(rest.since),
    source: opt(rest.source),
    enquiryType: opt(rest.enquiryType),
    city: opt(rest.city),
  };
  const count = audience(rule, props.ownerId ?? me.userId);
  const cities = [...new Set(accounts.flatMap((x) => x.city ?? []))].sort();
  const periods = (Object.keys(PERIODS) as Period[]).map((value) => ({
    value,
    label: t(`campaign.periods.${value}`),
  }));

  return (
    <FormModal
      title={t("campaign.newSegment")}
      size="lg"
      onClose={props.onClose}
      onSubmit={form.onSubmit(({ name }) => {
        const id = createSegment({ name, rule });
        toast.success(t("campaign.segmentCreated"));
        props.onCreated?.(id);
        props.onClose();
      })}
    >
      <TextInput
        label={t("campaign.segmentName")}
        required
        data-autofocus
        maxLength={100}
        {...form.getInputProps("name")}
      />
      <Input.Wrapper label={t("campaign.who")} labelElement="div">
        <SegmentedControl
          fullWidth
          aria-label={t("campaign.who")}
          data={AUDIENCES.map((value) => ({ value, label: whoName(value) }))}
          {...form.getInputProps("who")}
        />
      </Input.Wrapper>
      {forCustomers && (
        <>
          <Text size="sm" fw={600}>
            {t("campaign.customersOnly")}
          </Text>
          <div className="two-columns">
            <Select
              clearable
              label={t("common.status")}
              data={lifecycle.stages.map((s) => ({ value: s.id, label: s.name }))}
              {...form.getInputProps("accountStatus")}
            />
            <Select
              clearable
              label={t("comeback.label")}
              data={COMEBACKS.map((value) => ({ value, label: t(`comeback.${value}`) }))}
              {...form.getInputProps("comeback")}
            />
            <Select
              clearable
              label={t("campaign.completed")}
              data={periods}
              {...form.getInputProps("completed")}
            />
          </div>
          {completed === "M11_12" && (
            <Text size="sm" c="dimmed">
              {t("campaign.yearlyHint")}
            </Text>
          )}
          <Text size="sm" fw={600}>
            {t("campaign.forEveryone")}
          </Text>
        </>
      )}
      <div className="two-columns">
        <Select
          clearable
          label={t("campaign.since")}
          data={periods}
          {...form.getInputProps("since")}
        />
        <Select
          clearable
          label={t("campaign.work")}
          data={enquiryTypeOptions()}
          {...form.getInputProps("enquiryType")}
        />
        <Select
          clearable
          label={t("common.source")}
          data={sourceOptions()}
          {...form.getInputProps("source")}
        />
        <Select
          clearable
          label={t("account.city")}
          data={cities}
          {...form.getInputProps("city")}
        />
      </div>
      <Text size="sm">
        {t("campaign.matched", { count: count.matched })}. {t("campaign.by_EMAIL")}:{" "}
        {count.EMAIL.receiving}. {t("campaign.by_SMS")}: {count.SMS.receiving}.
      </Text>
    </FormModal>
  );
}
