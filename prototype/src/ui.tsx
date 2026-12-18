import {
  Alert,
  Anchor,
  Avatar,
  Badge,
  Breadcrumbs,
  Button,
  Card,
  Group,
  Skeleton,
  Stack,
  Tabs,
  Text,
  TextInput,
  type TextInputProps,
  ThemeIcon,
  Title,
  Tooltip,
} from "@mantine/core";
import {
  ArrowLeft,
  CloudOff,
  Inbox,
  Info,
  Mail,
  Phone,
  Search,
  SearchX,
  TriangleAlert,
} from "lucide-react";
import { DataTable, type DataTableSortStatus } from "mantine-datatable";
import { type ReactNode, useState } from "react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";
import type {
  AccountStatus,
  Comeback,
  CampaignStatus,
  Contact,
  PrivacyNotice,
  LifecycleStage,
  ProjectStatus,
  Stage,
} from "./model";
import { useTime } from "./format";
import { useStore } from "./store";
import { toast } from "./toast";

const PAGE_SIZE = 20;

/** Initials in a colour that stays the same for the same name. Round for people, square for businesses. */
export const NameAvatar = (props: { name: string; square?: boolean; size?: number }) => (
  <Avatar
    name={props.name}
    color="initials"
    radius={props.square ? "md" : "xl"}
    size={props.size ?? 36}
    aria-hidden
  />
);

/** A person or business with avatar, name and an optional second line. */
export function Person(props: {
  name: string;
  sub?: ReactNode;
  to?: string;
  square?: boolean;
  size?: number;
}) {
  const { name, sub, to, square, size } = props;
  const isSmall = size !== undefined && size < 30;
  return (
    <Group gap={isSmall ? 8 : "sm"} wrap="nowrap" className={isSmall ? "person nowrap" : "person"}>
      <NameAvatar name={name} square={square} size={size} />
      <div>
        {to ? (
          <TextLink to={to}>{name}</TextLink>
        ) : (
          <Text inherit fw={isSmall ? undefined : 600} lh={1.35}>
            {name}
          </Text>
        )}
        {sub && (
          <Text size="xs" c="dimmed">
            {sub}
          </Text>
        )}
      </div>
    </Group>
  );
}

/** A link to another page, in the text size around it. */
export const TextLink = (props: { to: string; children: ReactNode; plain?: boolean }) => (
  <Anchor component={Link} to={props.to} inherit fw={props.plain ? undefined : 600}>
    {props.children}
  </Anchor>
);

export function PageHeader(props: {
  title: string;
  subtitle?: ReactNode;
  avatar?: ReactNode;
  back?: { to: string; label: string };
  tags?: ReactNode;
  actions?: ReactNode;
}) {
  return (
    <header className="page-header">
      {props.back && (
        <Breadcrumbs mb="xs" fz="sm">
          <Anchor component={Link} to={props.back.to} inherit>
            {props.back.label}
          </Anchor>
          <Text inherit c="dimmed">
            {props.title}
          </Text>
        </Breadcrumbs>
      )}
      <Group justify="space-between" gap="sm">
        <Group gap="md" wrap="nowrap" flex="1 1 320px" miw={0}>
          {props.avatar}
          <div>
            <Group gap="xs">
              <Title order={1} fz={24} className="page-title">
                {props.title}
              </Title>
              {props.tags}
            </Group>
            {props.subtitle && (
              <Text c="dimmed" size="sm">
                {props.subtitle}
              </Text>
            )}
          </div>
        </Group>
        {props.actions && <Group gap="xs">{props.actions}</Group>}
      </Group>
    </header>
  );
}

/** The key facts of a record, in one strip under its title. */
export function Facts({ items }: { items: [label: string, value: ReactNode][] }) {
  return (
    <Card component="dl" className="facts">
      {items.map(([label, value]) => (
        <div key={label}>
          <dt>{label}</dt>
          <dd>{value || <NotSet />}</dd>
        </div>
      ))}
    </Card>
  );
}

const NotSet = () => <Muted>{useTranslation().t("common.none")}</Muted>;

/** The parts of a record or page. Uncontrolled unless a value is given. */
export function PageTabs(props: {
  items: { key: string; label: string; count?: number; children: ReactNode }[];
  value?: string;
  onChange?: (key: string) => void;
}) {
  return (
    <Tabs
      value={props.value}
      defaultValue={props.value === undefined ? props.items[0]?.key : undefined}
      onChange={(key) => key && props.onChange?.(key)}
      keepMounted={false}
    >
      <Tabs.List mb="md">
        {props.items.map(({ key, label, count }) => (
          <Tabs.Tab
            key={key}
            value={key}
            rightSection={
              count ? (
                <Badge size="sm" circle color="gray">
                  {count}
                </Badge>
              ) : undefined
            }
          >
            {label}
          </Tabs.Tab>
        ))}
      </Tabs.List>
      {props.items.map(({ key, children }) => (
        <Tabs.Panel key={key} value={key}>
          {children}
        </Tabs.Panel>
      ))}
    </Tabs>
  );
}

/** A centred message with an icon, for empty, missing and failed content. */
export function Notice(props: {
  icon?: ReactNode;
  color?: string;
  title: string;
  text?: string;
  children?: ReactNode;
}) {
  return (
    <Stack align="center" gap="xs" py="xl" ta="center">
      <ThemeIcon size={52} radius="xl" variant="light" color={props.color ?? "gray"}>
        {props.icon ?? <Inbox size={24} />}
      </ThemeIcon>
      <Text fw={props.text ? 600 : undefined} c={props.text ? undefined : "dimmed"}>
        {props.title}
      </Text>
      {props.text && (
        <Text c="dimmed" size="sm">
          {props.text}
        </Text>
      )}
      {props.children}
    </Stack>
  );
}

/** Shows the loading or error state chosen in the prototype bar instead of the page. */
export function PageBody({ children }: { children: ReactNode }) {
  const { t } = useTranslation();
  const { pageState, setPageState } = useStore();
  if (pageState === "loading") {
    return (
      <Card role="status" aria-label={t("common.loading")}>
        <Stack>
          <Skeleton height={28} width="40%" />
          {[100, 96, 98, 90, 94, 60].map((width) => (
            <Skeleton key={width} height={16} width={`${width}%`} />
          ))}
        </Stack>
      </Card>
    );
  }
  if (pageState === "error") {
    return (
      <Card>
        <Notice
          icon={<CloudOff size={24} />}
          color="orange"
          title={t("common.errorTitle")}
          text={t("common.errorText")}
        >
          <Button variant="default" onClick={() => setPageState("normal")}>
            {t("common.retry")}
          </Button>
        </Notice>
      </Card>
    );
  }
  return children;
}

export function NotFound({ back }: { back: { to: string; label: string } }) {
  const { t } = useTranslation();
  return (
    <Card>
      <Notice
        icon={<SearchX size={24} />}
        title={t("common.notFoundTitle")}
        text={t("common.notFoundText")}
      >
        <Button
          component={Link}
          to={back.to}
          variant="default"
          leftSection={<ArrowLeft size={16} />}
        >
          {back.label}
        </Button>
      </Notice>
    </Card>
  );
}

export const SearchInput = (
  props: {
    label: string;
    value: string;
    onChange: (value: string) => void;
  } & Pick<TextInputProps, "className">,
) => (
  <TextInput
    type="search"
    className="search"
    leftSection={<Search size={16} />}
    placeholder={props.label}
    aria-label={props.label}
    value={props.value}
    onChange={(e) => props.onChange(e.currentTarget.value)}
  />
);

export interface Column<T> {
  key: string;
  title: string;
  render: (row: T) => ReactNode;
  sorter?: (a: T, b: T) => number;
  width?: string | number;
  align?: "left" | "right";
}

/** A table with the filters on top. */
export function RecordList<T extends { id: string }>(props: {
  rows: T[];
  toolbar?: ReactNode;
  columns: Column<T>[];
  empty: string;
  filtered: boolean;
  onClearFilters: () => void;
}) {
  const { t } = useTranslation();
  const { pageState } = useStore();
  const [page, setPage] = useState(1);
  // Unsorted until the user picks a column, so the order of the store stays.
  const [sort, setSort] = useState<DataTableSortStatus<T>>({
    columnAccessor: "",
    direction: "asc",
  });

  const sorter = props.columns.find((c) => c.key === sort.columnAccessor)?.sorter;
  const rows = pageState === "empty" ? [] : [...props.rows];
  if (sorter) rows.sort((a, b) => sorter(a, b) * (sort.direction === "asc" ? 1 : -1));
  const filtered = props.filtered && pageState !== "empty";
  const current = Math.min(page, Math.max(1, Math.ceil(rows.length / PAGE_SIZE)));
  const shown = rows.slice((current - 1) * PAGE_SIZE, current * PAGE_SIZE);

  const toolbar = props.toolbar && <div className="filters">{props.toolbar}</div>;
  const empty = (
    <Notice
      icon={filtered ? <SearchX size={24} /> : undefined}
      title={filtered ? t("common.noMatches") : props.empty}
    >
      {filtered && (
        <Button variant="default" onClick={props.onClearFilters}>
          {t("common.clearFilters")}
        </Button>
      )}
    </Notice>
  );

  return (
    <Card padding={0} className="record-table">
      {toolbar}
      {rows.length === 0 ? (
        empty
      ) : (
        <DataTable<T>
          idAccessor="id"
          records={shown}
          columns={props.columns.map((c) => ({
            accessor: c.key,
            title: c.title,
            render: c.render,
            sortable: Boolean(c.sorter),
            textAlign: c.align,
            width: c.width,
          }))}
          highlightOnHover
          verticalSpacing="sm"
          horizontalSpacing="md"
          styles={{ table: { minWidth: 860 } }}
          sortStatus={sort}
          onSortStatusChange={setSort}
          page={current}
          onPageChange={setPage}
          totalRecords={rows.length}
          recordsPerPage={PAGE_SIZE}
          paginationText={({ totalRecords }) => t("common.total", { count: totalRecords })}
        />
      )}
    </Card>
  );
}

export const Count = ({ value }: { value: number }) => (
  <Badge size="sm" circle={value < 10} color="gray">
    {value}
  </Badge>
);

export function Panel(props: {
  title: string;
  count?: number;
  extra?: ReactNode;
  danger?: boolean;
  children: ReactNode;
}) {
  return (
    <Card component="section" fz="sm">
      <Group justify="space-between" mb="md" mih={30} gap="xs">
        <Group gap="xs">
          <Title order={2} fz="md" c={props.danger ? "red.8" : undefined}>
            {props.title}
          </Title>
          {props.count !== undefined && <Count value={props.count} />}
        </Group>
        {props.extra}
      </Group>
      {props.children}
    </Card>
  );
}

export const Muted = ({ children }: { children: ReactNode }) => (
  <Text span inherit c="dimmed">
    {children}
  </Text>
);

/** Phone and email of a person, one per line. */
export function ContactLines({ phone, email }: { phone?: string; email?: string }) {
  if (!phone && !email) return null;
  return (
    <ul className="contact-lines">
      {phone && (
        <li>
          <Phone size={15} /> <PhoneLink phone={phone} />
        </li>
      )}
      {email && (
        <li>
          <Mail size={15} /> <EmailLink email={email} />
        </li>
      )}
    </ul>
  );
}

/** Label and value pairs; missing values stay visible so people see what can be filled in. */
/** Everything known about a record, over the whole width at the top of its page. Empty fields are left out. */
export function TopDetails(props: {
  title: string;
  extra?: ReactNode;
  items: [label: string, value: ReactNode][];
  /** Longer text below the rest. */
  text?: [label: string, value?: string];
}) {
  const [label, value] = props.text ?? [];
  return (
    <Panel title={props.title} extra={props.extra}>
      <dl className="facts top-details">
        {props.items.map(
          ([name, content]) =>
            content && (
              <div key={name}>
                <dt>{name}</dt>
                <dd>{content}</dd>
              </div>
            ),
        )}
        {value && (
          <div className="wide">
            <dt>{label}</dt>
            <dd title={value}>{value}</dd>
          </div>
        )}
      </dl>
    </Panel>
  );
}

export function Details({ items }: { items: [label: string, value: ReactNode][] }) {
  return (
    <dl className="details">
      {items.map(([label, value]) => (
        <div key={label}>
          <dt>{label}</dt>
          <dd>{value || <NotSet />}</dd>
        </div>
      ))}
    </dl>
  );
}

export const PhoneLink = ({ phone }: { phone?: string }) =>
  phone ? (
    <Anchor href={`tel:${phone.replaceAll(" ", "")}`} inherit className="nowrap">
      {phone}
    </Anchor>
  ) : null;
export const EmailLink = ({ email }: { email?: string }) =>
  email ? (
    <Anchor href={`mailto:${email}`} inherit>
      {email}
    </Anchor>
  ) : null;

/** The colours a business can choose for its stages, as colours of the theme. */
export const STAGE_COLORS: Record<LifecycleStage["color"], string> = {
  default: "gray",
  cyan: "cyan",
  blue: "indigo",
  green: "teal",
  gold: "orange",
  purple: "grape",
  red: "red",
};

const CAMPAIGN_COLORS: Record<CampaignStatus, string> = {
  DRAFT: "gray",
  SCHEDULED: "indigo",
  PAUSED: "orange",
  SENT: "teal",
};

export function ProjectTag({ status }: { status: ProjectStatus }) {
  return <LifecycleTag id={status} stages={useStore().projectStages} />;
}
export function CampaignTag({ status }: { status: CampaignStatus }) {
  const { t } = useTranslation();
  return <Badge color={CAMPAIGN_COLORS[status]}>{t(`campaignStatus.${status}`)}</Badge>;
}
export function StageTag({ stage }: { stage: Stage }) {
  return <LifecycleTag id={stage} stages={useStore().leadStages} />;
}
export function AccountTag({ status }: { status: AccountStatus }) {
  return <LifecycleTag id={status} stages={useStore().lifecycle.stages} />;
}
function LifecycleTag({ id, stages }: { id: string; stages: LifecycleStage[] }) {
  const stage = stages.find((s) => s.id === id);
  return <Badge color={STAGE_COLORS[stage?.color ?? "default"]}>{stage?.name ?? id}</Badge>;
}
/** Says how a customer or person came back. The system works it out, so nobody has to set it. */
export function ComebackTag({ value }: { value?: Comeback }) {
  const { t } = useTranslation();
  if (!value) return null;
  return (
    <Tooltip label={t(`comeback.${value}_why`)} multiline maw={280}>
      <Badge variant="outline" color={value === "RETURNED" ? "grape" : "pink"}>
        {t(`comeback.${value}`)}
      </Badge>
    </Tooltip>
  );
}

/** Links only when the user may open the account; a lead can belong to the customer of a colleague. */
export function AccountLink({ id }: { id?: string }) {
  const { accounts, accountName } = useStore();
  return accounts.some((a) => a.id === id) ? (
    <TextLink to={`/accounts/${id}`} plain>
      {accountName(id)}
    </TextLink>
  ) : (
    accountName(id)
  );
}

export function PrivacyStatus(props: { notice: PrivacyNotice; notifiedAt?: string }) {
  const { t } = useTranslation();
  const time = useTime();
  if (props.notice === "PENDING") return <Badge color="orange">{t("privacy.PENDING")}</Badge>;
  return props.notice === "NOTIFIED" && props.notifiedAt
    ? t("privacy.notifiedOn", { date: time.date(props.notifiedAt) })
    : t(`privacy.${props.notice}`);
}

export function PrivacyAlert(props: { kind: "leads" | "contacts"; id: string; name: string }) {
  const { t } = useTranslation();
  const { markNotified } = useStore();
  return (
    <Alert color="yellow" icon={<TriangleAlert />} title={t("privacy.PENDING")}>
      <Group justify="space-between" gap="xs">
        <Text size="sm" flex="1 1 220px">
          {t("privacy.why", { name: props.name })}
        </Text>
        <Button
          size="xs"
          variant="default"
          onClick={() => {
            markNotified(props.kind, props.id);
            toast.success(t("privacy.marked"));
          }}
        >
          {t("privacy.mark")}
        </Button>
      </Group>
    </Alert>
  );
}

/** Says that the email already belongs to someone, and offers that contact when it can be used. */
export function EmailTakenAlert(props: {
  email: string;
  /** Missing when the user may not see the contact. */
  match?: Contact;
  text: string;
  onUse?: () => void;
}) {
  const { t } = useTranslation();
  const { email, match, text, onUse } = props;
  return (
    <Alert
      color={match ? undefined : "yellow"}
      icon={match ? <Info /> : <TriangleAlert />}
      title={match ? t("win.matchTitle", { name: match.name }) : t("win.blockedTitle", { email })}
    >
      <Group justify="space-between" gap="xs">
        <Text size="sm" flex="1 1 220px">
          {text}
        </Text>
        {onUse && (
          <Button size="xs" variant="default" onClick={onUse}>
            {t("win.useMatch")}
          </Button>
        )}
      </Group>
    </Alert>
  );
}

/** For buttons whose place matters now but whose form comes in a later round. */
export function useLater() {
  const { t } = useTranslation();
  return () => void toast.info(t("proto.later"));
}
