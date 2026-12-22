import {
  ActionIcon,
  AppShell,
  Avatar,
  Badge,
  Burger,
  Group,
  Menu,
  NavLink,
  ScrollArea,
  Text,
  Title,
  Tooltip,
  UnstyledButton,
} from "@mantine/core";
import { useDisclosure } from "@mantine/hooks";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import {
  Contact,
  FolderKanban,
  Funnel,
  House,
  Inbox,
  type LucideIcon,
  Megaphone,
  PanelLeft,
  Settings,
  SquareCheckBig,
  Users,
} from "lucide-react";
import { useTranslation } from "react-i18next";
import { Link, Outlet, useLocation } from "react-router";
import { useMayUseCampaigns } from "../../campaigns/useMayUseCampaigns";
import {
  getGetSessionQueryKey,
  useGetSession,
} from "../../api/generated/endpoints/session-controller/session-controller";
import { useChangeAcceptingWork } from "../../api/generated/endpoints/member-controller/member-controller";
import { apiErrorKey } from "../../api/http";
import { CustomerSpotlight } from "../../customers/CustomerSpotlight";
import { useGetInboxSummary } from "../../api/generated/endpoints/inbox-controller/inbox-controller";
import { useMayUsePool } from "../../pool/useMayUsePool";
import { useSignOut } from "../../session/useSignOut";
import { useMayManageSettings } from "../../settings/useMayManageSettings";
import { CalendarConnectionModal } from "../../calendar/CalendarConnectionModal";
import { useCalendarReturn } from "../../calendar/useCalendarReturn";
import { NewMenu } from "./NewMenu";
import { NotificationBell } from "./NotificationBell";
import { TenantSwitcher } from "./TenantSwitcher";

interface NavItem {
  to: string;
  labelKey:
    | "nav.home"
    | "nav.inbox"
    | "nav.customers"
    | "nav.leads"
    | "nav.pool"
    | "nav.campaigns"
    | "nav.projects"
    | "nav.tasks"
    | "nav.settings";
  icon: LucideIcon;
  /** A count shown beside the label, such as unread mail. */
  badge?: number;
}

interface NavGroup {
  labelKey: "nav.groups.work" | "nav.groups.sales" | "nav.groups.marketing" | "nav.groups.system";
  items: NavItem[];
}

/** Menu groups; later sprints add their pages here. Settings only for roles that may change them. */
function useNavGroups(): NavGroup[] {
  const mayManageSettings = useMayManageSettings();
  const mayUsePool = useMayUsePool();
  const mayUseCampaigns = useMayUseCampaigns();
  // Every member has Assigned to me; the unread count adds the shared mailbox for roles with the switch
  const unread = useGetInboxSummary({ query: { refetchInterval: 60_000 } }).data?.unread;
  const groups: NavGroup[] = [
    {
      labelKey: "nav.groups.work",
      items: [
        { to: "/", labelKey: "nav.home", icon: House },
        { to: "/inbox", labelKey: "nav.inbox", icon: Inbox, badge: unread ?? 0 },
        { to: "/tasks", labelKey: "nav.tasks", icon: SquareCheckBig },
      ],
    },
    {
      labelKey: "nav.groups.sales",
      items: [
        ...(mayUsePool ? [{ to: "/pool", labelKey: "nav.pool" as const, icon: Users }] : []),
        { to: "/leads", labelKey: "nav.leads", icon: Funnel },
        { to: "/projects", labelKey: "nav.projects", icon: FolderKanban },
        { to: "/customers", labelKey: "nav.customers", icon: Contact },
      ],
    },
  ];
  if (mayUseCampaigns) {
    groups.push({
      labelKey: "nav.groups.marketing",
      items: [{ to: "/campaigns", labelKey: "nav.campaigns", icon: Megaphone }],
    });
  }
  if (mayManageSettings) {
    groups.push({
      labelKey: "nav.groups.system",
      items: [{ to: "/settings", labelKey: "nav.settings", icon: Settings }],
    });
  }
  return groups;
}

export function AppLayout() {
  const { t } = useTranslation();
  const [mobileOpened, { toggle: toggleMobile, close: closeMobile }] = useDisclosure();
  const [folded, { toggle: toggleFolded }] = useDisclosure();
  const session = useGetSession();
  const navGroups = useNavGroups();
  const tenantKey = `${session.data?.user.id ?? ""}-${session.data?.currentTenant?.id ?? ""}`;

  return (
    <AppShell
      header={{ height: 60 }}
      navbar={{ width: folded ? 72 : 250, breakpoint: "sm", collapsed: { mobile: !mobileOpened } }}
      padding="lg"
    >
      <AppShell.Header px="lg">
        <Group h="100%" gap="sm" wrap="nowrap">
          <Burger
            opened={mobileOpened}
            onClick={toggleMobile}
            hiddenFrom="sm"
            size="sm"
            aria-label={t("app.toggleNavigation")}
          />
          <ActionIcon
            variant="subtle"
            color="gray"
            size="lg"
            visibleFrom="sm"
            aria-label={t("nav.collapse")}
            onClick={toggleFolded}
          >
            <PanelLeft size={18} />
          </ActionIcon>
          <Title order={4}>{t("app.name")}</Title>
          <Group ml="auto" gap="sm" wrap="nowrap">
            <CustomerSpotlight />
            <NewMenu />
            <NotificationBell />
            <UserMenu />
          </Group>
        </Group>
      </AppShell.Header>

      <AppShell.Navbar>
        <ScrollArea h="100%" type="never">
          <Group p="sm" pb={4}>
            <TenantSwitcher folded={folded} />
          </Group>
          {navGroups.map((group) => (
            <div key={group.labelKey}>
              <Text size="xs" fw={600} c="dimmed" px="lg" pt="md" pb={4} aria-hidden={folded}>
                {folded ? " " : t(group.labelKey)}
              </Text>
              {group.items.map((item) => (
                <SideLink key={item.to} item={item} folded={folded} onNavigate={closeMobile} />
              ))}
            </div>
          ))}
        </ScrollArea>
      </AppShell.Navbar>

      <AppShell.Main>
        {/* A new key per user and tenant drops the state of the previous tenant's pages */}
        <Outlet key={tenantKey} />
      </AppShell.Main>
    </AppShell>
  );
}

function SideLink({
  item,
  folded,
  onNavigate,
}: {
  item: NavItem;
  folded: boolean;
  onNavigate: () => void;
}) {
  const { t } = useTranslation();
  const { pathname } = useLocation();
  const label = t(item.labelKey);
  const Icon = item.icon;
  const link = (
    <NavLink
      component={Link}
      to={item.to}
      aria-label={label}
      label={folded ? undefined : label}
      leftSection={<Icon size={18} />}
      rightSection={
        item.badge !== undefined && item.badge > 0 && !folded ? (
          <Badge size="sm" circle variant="light">
            {item.badge}
          </Badge>
        ) : undefined
      }
      active={item.to === "/" ? pathname === "/" : pathname.startsWith(item.to)}
      onClick={onNavigate}
      w="auto"
      mx="sm"
      py={8}
    />
  );
  return folded ? (
    <Tooltip label={label} position="right">
      {link}
    </Tooltip>
  ) : (
    link
  );
}

function UserMenu() {
  const { t } = useTranslation();
  const session = useGetSession();
  const { signOut } = useSignOut();
  const [calendarOpened, { open: openCalendar, close: closeCalendar }] = useDisclosure();
  useCalendarReturn();
  const queryClient = useQueryClient();
  // Pausing stops only automatic pool assignments to the member
  const changeAcceptingWork = useChangeAcceptingWork({
    mutation: {
      onSuccess: (_, { data }) => {
        notifications.show({
          color: "green",
          message: t(data.acceptingWork ? "nav.enquiriesResumed" : "nav.enquiriesPaused"),
        });
        void queryClient.invalidateQueries({ queryKey: getGetSessionQueryKey() });
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const user = session.data?.user;
  if (user === undefined) {
    return null;
  }
  const accepting = session.data?.currentTenant?.acceptingWork;
  return (
    <>
      <Menu position="bottom-end" width={220}>
        <Menu.Target>
          <UnstyledButton aria-label={t("nav.account")}>
            <Group gap="xs" wrap="nowrap">
              <Avatar name={user.displayName} color="initials" size="sm" />
              <Text size="sm" visibleFrom="sm">
                {user.displayName}
              </Text>
            </Group>
          </UnstyledButton>
        </Menu.Target>
        <Menu.Dropdown>
          <Menu.Label>{user.email}</Menu.Label>
          <Menu.Item onClick={openCalendar}>{t("nav.outlook")}</Menu.Item>
          {accepting !== undefined && (
            <Menu.Item
              onClick={() => {
                changeAcceptingWork.mutate({ id: user.id, data: { acceptingWork: !accepting } });
              }}
            >
              {t(accepting ? "nav.pauseEnquiries" : "nav.resumeEnquiries")}
            </Menu.Item>
          )}
          <Menu.Item onClick={signOut}>{t("nav.signOut")}</Menu.Item>
        </Menu.Dropdown>
      </Menu>
      <CalendarConnectionModal opened={calendarOpened} onClose={closeCalendar} />
    </>
  );
}
