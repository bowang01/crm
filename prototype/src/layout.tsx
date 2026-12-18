import {
  ActionIcon,
  AppShell,
  Avatar,
  Badge,
  Button,
  Group,
  Indicator,
  Menu,
  NavLink,
  Popover,
  ScrollArea,
  Select,
  Text,
  Tooltip,
  UnstyledButton,
} from "@mantine/core";
import { Spotlight, spotlight } from "@mantine/spotlight";
import {
  Bell,
  ChevronDown,
  ChevronsUpDown,
  Contact,
  FolderKanban,
  Funnel,
  House,
  Inbox,
  LogOut,
  type LucideIcon,
  Megaphone,
  PanelLeft,
  Plus,
  Search,
  Settings,
  SquareCheckBig,
  Users,
} from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, Navigate, Outlet, useLocation, useNavigate } from "react-router";
import { PERSONAS } from "./data";
import { useTime } from "./format";
import { useMyTasks } from "./history";
import { ContactModal } from "./pages/Contacts";
import { ProjectModal } from "./pages/Projects";
import { type PageState, userName, useStore } from "./store";
import { toast } from "./toast";
import { NameAvatar, Notice, useLater } from "./ui";

const NAV = {
  work: [
    ["home", House],
    ["inbox", Inbox],
    ["tasks", SquareCheckBig],
  ],
  sales: [
    ["pool", Users],
    ["leads", Funnel],
    ["projects", FolderKanban],
    ["contacts", Contact],
  ],
  marketing: [["campaigns", Megaphone]],
  system: [["settings", Settings]],
} as const satisfies Record<string, readonly (readonly [string, LucideIcon])[]>;
const NAV_GROUPS = ["work", "sales", "marketing", "system"] as const;
const PAGE_STATES: PageState[] = ["normal", "loading", "empty", "error"];

export function AppLayout() {
  const { t } = useTranslation();
  const { me, tenant, can } = useStore();
  const page = useLocation().pathname.split("/")[1];
  const isClosed = (page === "pool" || page === "campaigns") && !can[page];
  const [folded, setFolded] = useState(false);

  return (
    <>
      <PrototypeBar />
      <AppShell
        className="shell"
        mode="static"
        layout="alt"
        header={{ height: 60 }}
        navbar={{ width: folded ? 72 : 250, breakpoint: 0 }}
      >
        <AppShell.Navbar className="side">
          <SideMenu folded={folded} />
        </AppShell.Navbar>
        <AppShell.Header className="topbar" px="lg">
          <Group h="100%" gap="sm" wrap="nowrap">
            <ActionIcon
              variant="subtle"
              color="gray"
              size="lg"
              aria-label={t("nav.collapse")}
              onClick={() => setFolded(!folded)}
            >
              <PanelLeft size={18} />
            </ActionIcon>
            <Button
              variant="default"
              justify="flex-start"
              className="search-button"
              leftSection={<Search size={16} />}
              rightSection={
                <Badge size="sm" radius="sm" color="gray">
                  Ctrl K
                </Badge>
              }
              onClick={spotlight.open}
            >
              <Text inherit fw={400} c="dimmed" truncate>
                {t("nav.search")}
              </Text>
            </Button>
            <Group ml="auto" gap="sm" wrap="nowrap">
              <CreateMenu />
              <Notifications />
              <UserMenu />
            </Group>
          </Group>
        </AppShell.Header>
        <AppShell.Main className="page">
          <div className="page-inner">
            {/* A new key per user and tenant clears filters and forms, except what is in the address. */}
            {isClosed ? (
              <Navigate to="/home" replace />
            ) : (
              <Outlet key={`${me.userId}-${tenant.id}`} />
            )}
          </div>
        </AppShell.Main>
      </AppShell>
      <GlobalSearch />
    </>
  );
}

function SideMenu({ folded }: { folded: boolean }) {
  const { t } = useTranslation();
  const { pool, mails, can } = useStore();
  const { groups } = useMyTasks();
  const { pathname } = useLocation();
  const counts: Partial<Record<string, number>> = {
    pool: pool.length,
    inbox: mails.filter((m) => !m.readAt).length,
    tasks: groups.overdue.length + groups.today.length,
  };
  return (
    <ScrollArea h="100%" type="never">
      <Group p="sm" pb={4}>
        <TenantSwitcher folded={folded} />
      </Group>
      {NAV_GROUPS.filter((group) => group !== "marketing" || can.campaigns).map((group) => (
        <div key={group}>
          <Text size="xs" fw={600} c="dimmed" px="lg" pt="md" pb={4} aria-hidden={folded}>
            {folded ? " " : t(`nav.groups.${group}`)}
          </Text>
          {NAV[group].map(([key, Icon]) => {
            if (key === "pool" && !can.pool) return null;
            const name = t(`nav.${key}`);
            const count = counts[key];
            const link = (
              <NavLink
                key={key}
                component={Link}
                to={`/${key}`}
                className="nav-item"
                active={pathname.split("/")[1] === key}
                aria-label={name}
                label={folded ? undefined : name}
                leftSection={<Icon size={18} />}
                rightSection={
                  count && !folded ? (
                    <Badge size="sm" circle={count < 10}>
                      {count}
                    </Badge>
                  ) : undefined
                }
                w="auto"
                mx="sm"
                py={8}
              />
            );
            return folded ? (
              <Tooltip key={key} label={name} position="right">
                {link}
              </Tooltip>
            ) : (
              link
            );
          })}
        </div>
      ))}
    </ScrollArea>
  );
}

/** Finds records the user may see by name, and opens the chosen one. Also opens with Ctrl K. */
function GlobalSearch() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const { leads, projects, contacts, accountName, companyOf } = useStore();

  const group = (
    label: string,
    path: string,
    Icon: LucideIcon,
    rows: { id: string; name: string; sub?: string; phone?: string }[],
  ) => ({
    group: label,
    actions: rows.map((r) => ({
      id: `${path}-${r.id}`,
      label: r.name,
      description: r.sub,
      // Finds a phone number however the spaces are typed.
      keywords: r.phone && [r.phone, r.phone.replace(/\s/g, "")],
      leftSection: <Icon size={18} />,
      onClick: () => void navigate(`/${path}/${r.id}`),
    })),
  });

  return (
    <Spotlight
      actions={[
        group(
          t("nav.leads"),
          "leads",
          Funnel,
          leads.map((l) => ({ id: l.id, name: l.projectName, sub: l.name, phone: l.phone })),
        ),
        group(
          t("nav.projects"),
          "projects",
          FolderKanban,
          projects.map((x) => ({ id: x.id, name: x.name, sub: accountName(x.accountId) })),
        ),
        group(
          t("nav.contacts"),
          "contacts",
          Contact,
          contacts.map((c) => ({
            id: c.id,
            name: c.name,
            sub: companyOf(c),
            phone: c.phone,
          })),
        ),
      ]}
      limit={10}
      scrollable
      maxHeight={420}
      radius="lg"
      nothingFound={t("nav.noResults")}
      searchProps={{
        leftSection: <Search size={18} />,
        placeholder: t("nav.search"),
        "aria-label": t("nav.search"),
      }}
    />
  );
}

/** Adds any kind of record from any page. */
function CreateMenu() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const [dialog, setDialog] = useState<"contact" | "project">();
  const close = () => setDialog(undefined);
  return (
    <>
      <Menu position="bottom-end" width={200}>
        <Menu.Target>
          <Button leftSection={<Plus size={16} />}>{t("nav.create")}</Button>
        </Menu.Target>
        <Menu.Dropdown>
          <Menu.Item leftSection={<Funnel size={16} />} onClick={() => navigate("/leads/new")}>
            {t("lead.new")}
          </Menu.Item>
          <Menu.Item leftSection={<Contact size={16} />} onClick={() => setDialog("contact")}>
            {t("contact.new")}
          </Menu.Item>
          <Menu.Item leftSection={<FolderKanban size={16} />} onClick={() => setDialog("project")}>
            {t("project.new")}
          </Menu.Item>
        </Menu.Dropdown>
      </Menu>
      {dialog === "contact" && <ContactModal onClose={close} />}
      {dialog === "project" && <ProjectModal onClose={close} />}
    </>
  );
}

function UserMenu() {
  const { t } = useTranslation();
  const { me, can } = useStore();
  const navigate = useNavigate();
  const later = useLater();
  const name = userName(me.userId);
  return (
    <Menu position="bottom-end" width={200}>
      <Menu.Target>
        <UnstyledButton aria-label={t("nav.account")}>
          <Group gap="xs" wrap="nowrap">
            <NameAvatar name={name} />
            <div>
              <Text size="sm" fw={600} lh={1.2}>
                {name}
              </Text>
              <Text size="xs" c="dimmed">
                {can.name}
              </Text>
            </div>
            <ChevronDown size={14} />
          </Group>
        </UnstyledButton>
      </Menu.Target>
      <Menu.Dropdown>
        <Menu.Item leftSection={<Settings size={16} />} onClick={() => navigate("/settings")}>
          {t("settings.mine")}
        </Menu.Item>
        <Menu.Divider />
        <Menu.Item leftSection={<LogOut size={16} />} onClick={later}>
          {t("nav.signOut")}
        </Menu.Item>
      </Menu.Dropdown>
    </Menu>
  );
}

function TenantSwitcher({ folded }: { folded: boolean }) {
  const { t } = useTranslation();
  const { tenant, tenants, switchTenant } = useStore();
  const navigate = useNavigate();
  const canSwitch = tenants.length > 1;
  const content = (
    <Group gap="sm" wrap="nowrap" p={6}>
      <Avatar name={tenant.name} variant="filled" color="indigo" radius="md" size={36} />
      {!folded && (
        <>
          <Text size="sm" fw={600} lh={1.3} flex={1}>
            {tenant.name}
          </Text>
          {canSwitch && <ChevronsUpDown size={16} />}
        </>
      )}
    </Group>
  );

  if (!canSwitch) return content;
  return (
    <Menu width={240} position="bottom-start">
      <Menu.Target>
        <UnstyledButton
          flex={folded ? undefined : 1}
          title={t("nav.switchBusiness")}
          aria-label={t("nav.switchBusiness")}
        >
          {content}
        </UnstyledButton>
      </Menu.Target>
      <Menu.Dropdown>
        <Menu.Label>{t("nav.switchBusiness")}</Menu.Label>
        {tenants.map((x) => (
          <Menu.Item
            key={x.id}
            leftSection={<NameAvatar name={x.name} square size={24} />}
            fw={x.id === tenant.id ? 600 : undefined}
            onClick={() => {
              if (x.id === tenant.id) return;
              switchTenant(x.id);
              navigate("/home");
              toast.success(t("nav.switched", { name: x.name }));
            }}
          >
            {x.name}
          </Menu.Item>
        ))}
      </Menu.Dropdown>
    </Menu>
  );
}

function Notifications() {
  const { t } = useTranslation();
  const time = useTime();
  const { notifications, readNotifications } = useStore();
  const [open, setOpen] = useState(false);
  const unread = notifications.filter((n) => !n.readAt);

  return (
    <Popover opened={open} onChange={setOpen} position="bottom-end" width={340} shadow="md">
      <Popover.Target>
        <Indicator label={unread.length} size={16} color="red" disabled={unread.length === 0}>
          <ActionIcon
            variant="subtle"
            color="gray"
            size="lg"
            aria-label={t("notifications.title")}
            onClick={() => setOpen(!open)}
          >
            <Bell size={18} />
          </ActionIcon>
        </Indicator>
      </Popover.Target>
      <Popover.Dropdown p="xs">
        <Group justify="space-between" px={10} mih={30}>
          <Text fw={600}>{t("notifications.title")}</Text>
          {unread.length > 0 && (
            <Button
              variant="subtle"
              size="compact-sm"
              onClick={() => readNotifications(unread.map((n) => n.id))}
            >
              {t("notifications.markAll")}
            </Button>
          )}
        </Group>
        {notifications.length === 0 && (
          <Notice icon={<Bell size={22} />} title={t("notifications.empty")} />
        )}
        {notifications.map((n) => (
          <UnstyledButton
            key={n.id}
            component={Link}
            to={n.path}
            className="notification"
            onClick={() => {
              readNotifications([n.id]);
              setOpen(false);
            }}
          >
            <Text size="sm" fw={n.readAt ? 400 : 600}>
              {t(`notifications.${n.type}`, { subject: n.subject })}
            </Text>
            <Text size="xs" c="dimmed">
              {time.dateTime(n.createdAt)}
            </Text>
          </UnstyledButton>
        ))}
      </Popover.Dropdown>
    </Popover>
  );
}

/** Controls that exist only in the prototype, kept apart from the product itself. */
function PrototypeBar() {
  const { t } = useTranslation();
  const { me, tenant, memberships, roleOf, viewAs, pageState, setPageState, reset } = useStore();
  return (
    <div className="proto-bar">
      <strong>{t("proto.label")}</strong>
      <span className="proto-hint">{t("proto.hint")}</span>
      <label>
        {t("proto.viewAs")}
        <Select
          size="xs"
          w={200}
          allowDeselect={false}
          value={me.userId}
          onChange={(id) => id && viewAs(id)}
          data={PERSONAS.flatMap((id) => {
            // Ben works for one business only: choosing him switches to it.
            const own = memberships.filter((m) => m.userId === id && m.status === "ACTIVE");
            const member = own.find((m) => m.tenantId === tenant.id) ?? own[0];
            return member
              ? [{ value: id, label: `${userName(id)}, ${roleOf(member).name}` }]
              : [];
          })}
        />
      </label>
      <label>
        {t("proto.pageState")}
        <Select<PageState>
          size="xs"
          w={110}
          allowDeselect={false}
          value={pageState}
          onChange={(value) => value && setPageState(value)}
          data={PAGE_STATES.map((value) => ({ value, label: t(`proto.states.${value}`) }))}
        />
      </label>
      <Button
        size="xs"
        variant="default"
        onClick={() => {
          reset();
          toast.success(t("proto.resetDone"));
        }}
      >
        {t("proto.reset")}
      </Button>
    </div>
  );
}
