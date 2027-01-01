import {
  ActionIcon,
  AppShell,
  Avatar,
  Box,
  Burger,
  CloseButton,
  Divider,
  Group,
  Menu,
  NavLink,
  ScrollArea,
  Text,
  Tooltip,
  UnstyledButton,
} from "@mantine/core";
import clsx from "clsx";
import { useDisclosure } from "@mantine/hooks";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import {
  ChevronDown,
  Contact,
  FolderKanban,
  Funnel,
  House,
  Inbox,
  type LucideIcon,
  Megaphone,
  PanelLeft,
  ReceiptText,
  Settings,
  SquareCheckBig,
  Users,
  UsersRound,
} from "lucide-react";
import { useTranslation } from "react-i18next";
import { Link, Outlet, useLocation } from "react-router";
import { useInboxEvents } from "../../inbox/useInboxEvents";
import {
  getGetSessionQueryKey,
  useGetSession,
} from "../../api/generated/endpoints/session-controller/session-controller";
import { useChangeAcceptingWork } from "../../api/generated/endpoints/member-controller/member-controller";
import { apiErrorKey } from "../../api/http";
import { CustomerSpotlight } from "../../customers/CustomerSpotlight";
import { useGetInboxSummary } from "../../api/generated/endpoints/inbox-controller/inbox-controller";
import { Permission } from "../../api/generated/model";
import { useSignOut } from "../../session/useSignOut";
import { useIsAdmin, useIsDemo, useMay } from "../permissions/useMay";
import { TEAM_PATH } from "../../team/TeamPage";
import { CalendarConnectionModal } from "../../calendar/CalendarConnectionModal";
import { useCalendarReturn } from "../../calendar/useCalendarReturn";
import { OwnAccountMenuItem } from "../../demo/OwnAccountMenuItem";
import { ResetDemoMenuItem } from "../../demo/ResetDemoMenuItem";
import { NewMenu } from "./NewMenu";
import { NotificationBell } from "./NotificationBell";
import classes from "./AppLayout.module.css";
import { TenantSwitcher } from "./TenantSwitcher";
import { useIsMobile, useIsTablet } from "../responsive";
import { useState } from "react";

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
    | "nav.invoices"
    | "nav.tasks"
    | "nav.settings"
    | "nav.team";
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
  const may = useMay();
  const isAdmin = useIsAdmin();
  // Settings is the business configuration; Team is members and teams, with roles for admins (who have both)
  const maySeeSettings = may(Permission.MANAGE_SETTINGS);
  const maySeeTeam = may(Permission.MANAGE_MEMBERS) || isAdmin;
  const mayUsePool = may(Permission.USE_POOL);
  const mayUseCampaigns = may(Permission.USE_CAMPAIGNS);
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
        { to: "/invoices", labelKey: "nav.invoices", icon: ReceiptText },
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
  const system: NavItem[] = [
    ...(maySeeTeam ? [{ to: TEAM_PATH, labelKey: "nav.team" as const, icon: UsersRound }] : []),
    ...(maySeeSettings
      ? [{ to: "/settings", labelKey: "nav.settings" as const, icon: Settings }]
      : []),
  ];
  if (system.length > 0) {
    groups.push({ labelKey: "nav.groups.system", items: system });
  }
  return groups;
}

export function AppLayout() {
  const { t } = useTranslation();
  const [mobileOpened, { toggle: toggleMobile, close: closeMobile }] = useDisclosure();
  const isMobile = useIsMobile();
  const isTablet = useIsTablet();
  // Until the member folds or unfolds the menu themselves, it is folded to icons on a tablet.
  // On a phone the menu is a full-width drawer, so it is never folded there.
  const [foldChoice, setFoldChoice] = useState<boolean | null>(null);
  const folded = !isMobile && (foldChoice ?? isTablet);
  const toggleFolded = () => {
    setFoldChoice(!folded);
  };
  const session = useGetSession();
  const navGroups = useNavGroups();
  const tenantKey = `${session.data?.user.id ?? ""}-${session.data?.currentTenant?.id ?? ""}`;
  useInboxEvents(tenantKey);

  return (
    <AppShell
      layout="alt"
      header={{ height: 56 }}
      navbar={{ width: folded ? 72 : 256, breakpoint: "sm", collapsed: { mobile: !mobileOpened } }}
      padding={{ base: "md", sm: "lg", lg: "xl" }}
    >
      <AppShell.Header className={classes.header} px={{ base: "md", sm: "lg" }}>
        <Group h="100%" gap="xs" wrap="nowrap">
          <Burger
            opened={mobileOpened}
            onClick={toggleMobile}
            hiddenFrom="sm"
            size="sm"
            aria-label={t("app.toggleNavigation")}
          />
          <ActionIcon
            size="lg"
            visibleFrom="sm"
            aria-label={t("nav.collapse")}
            aria-expanded={!folded}
            onClick={toggleFolded}
          >
            <PanelLeft size={18} />
          </ActionIcon>
          <CustomerSpotlight />
          <Group ml="auto" gap={6} wrap="nowrap">
            <NewMenu />
            <NotificationBell />
            <Divider orientation="vertical" my={14} mx={4} visibleFrom="sm" />
            <UserMenu />
          </Group>
        </Group>
      </AppShell.Header>

      <AppShell.Navbar className={classes.navbar} withBorder={false}>
        {/* The border comes from the module CSS so it uses the sidebar line colour */}
        <AppShell.Section className={clsx(classes.brand, folded && classes.brandFolded)}>
          <UnstyledButton
            component={Link}
            to="/"
            aria-label={t("app.name")}
            onClick={closeMobile}
            className={clsx(classes.brandLink, folded && classes.brandLinkFolded)}
          >
            <span className="crm-brand-mark" aria-hidden>
              {t("app.mark")}
            </span>
            {!folded && (
              <Text component="span" className={classes.brandName} aria-hidden>
                {t("app.name")}
              </Text>
            )}
          </UnstyledButton>
          <CloseButton
            hiddenFrom="sm"
            className={classes.closeMobile}
            variant="transparent"
            aria-label={t("app.toggleNavigation")}
            onClick={closeMobile}
          />
        </AppShell.Section>
        <AppShell.Section grow component={ScrollArea} type="never" py="xs">
          {navGroups.map((group, index) => (
            <div key={group.labelKey}>
              {folded ? (
                index > 0 && <div className={classes.groupDivider} aria-hidden />
              ) : (
                <Text className={classes.groupLabel}>{t(group.labelKey)}</Text>
              )}
              {group.items.map((item) => (
                <SideLink key={item.to} item={item} folded={folded} onNavigate={closeMobile} />
              ))}
            </div>
          ))}
        </AppShell.Section>
        <AppShell.Section className={classes.footer}>
          <TenantSwitcher folded={folded} />
        </AppShell.Section>
      </AppShell.Navbar>

      <AppShell.Main className={classes.main}>
        {/* A new key per user and tenant drops the state of the previous tenant's pages */}
        <div className={classes.content}>
          <Outlet key={tenantKey} />
        </div>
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
  const hasBadge = item.badge !== undefined && item.badge > 0;
  const link = (
    <NavLink
      component={Link}
      to={item.to}
      aria-label={label}
      label={folded ? undefined : label}
      leftSection={<Icon size={18} strokeWidth={1.75} />}
      rightSection={
        hasBadge && !folded ? (
          <span className={classes.navBadge}>
            {(item.badge ?? 0) > 99 ? t("nav.badgeOverflow", { count: 99 }) : item.badge}
          </span>
        ) : undefined
      }
      active={item.to === "/" ? pathname === "/" : pathname.startsWith(item.to)}
      onClick={onNavigate}
      classNames={{
        root: clsx(classes.link, folded && classes.linkFolded),
        section: classes.linkSection,
        body: classes.linkBody,
      }}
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
  const demo = useIsDemo();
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
  const role = session.data?.currentTenant?.role;
  return (
    <>
      <Menu position="bottom-end" width={240}>
        <Menu.Target>
          <UnstyledButton aria-label={t("nav.account")} className={classes.account}>
            <Group gap="sm" wrap="nowrap">
              <Avatar name={user.displayName} color="initials" size={32} />
              <Box visibleFrom="sm">
                <Text size="sm" fw={500} lh={1.3}>
                  {user.displayName}
                </Text>
                {role !== undefined && (
                  <Text size="xs" c="dimmed" lh={1.3}>
                    {role.name}
                  </Text>
                )}
              </Box>
              <ChevronDown size={14} color="var(--mantine-color-dimmed)" />
            </Group>
          </UnstyledButton>
        </Menu.Target>
        <Menu.Dropdown>
          <Menu.Label>{user.email}</Menu.Label>
          <Menu.Item component={Link} to="/my-settings">
            {t("nav.mySettings")}
          </Menu.Item>
          <Menu.Item onClick={openCalendar}>{t("nav.calendar")}</Menu.Item>
          {/* Member changes are off in the demo business (docs/adr/0024) */}
          {accepting !== undefined && !demo && (
            <Menu.Item
              onClick={() => {
                changeAcceptingWork.mutate({ id: user.id, data: { acceptingWork: !accepting } });
              }}
            >
              {t(accepting ? "nav.pauseEnquiries" : "nav.resumeEnquiries")}
            </Menu.Item>
          )}
          {user.platformAdmin && (
            <Menu.Item component={Link} to="/platform">
              {t("platform.title")}
            </Menu.Item>
          )}
          <OwnAccountMenuItem />
          <ResetDemoMenuItem />
          <Menu.Item onClick={signOut}>{t("nav.signOut")}</Menu.Item>
        </Menu.Dropdown>
      </Menu>
      <CalendarConnectionModal opened={calendarOpened} onClose={closeCalendar} />
    </>
  );
}
