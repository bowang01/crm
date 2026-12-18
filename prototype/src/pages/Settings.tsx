import { Button, Group, NavLink, Text } from "@mantine/core";
import {
  Building2,
  CircleUser,
  FolderKanban,
  ListChecks,
  Funnel,
  type LucideIcon,
  MessageSquareText,
  Network,
  Package,
  Plug,
  Receipt,
  ShieldCheck,
  Tag,
  Users,
} from "lucide-react";
import type { ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { Link, useParams } from "react-router";
import { ADMIN } from "../model";
import { userName, useStore } from "../store";
import { BillingSettings, EnquiryTypeSettings, PriceListSettings, ProfileSettings } from "../business";
import { SourceSettings } from "../sources";
import { TemplateSettings } from "../templates";
import { AccountLifecycle, LeadLifecycle, ProjectLifecycle } from "./LifecycleSettings";
import { MembersPanel, RolesPanel, TeamsPanel } from "./TeamSettings";
import { Details, PageBody, PageHeader, Panel, useLater } from "../ui";

interface Section {
  key: string;
  label: string;
  icon: LucideIcon;
  content: ReactNode;
}

export function Settings() {
  const { section } = useParams();
  const { t } = useTranslation();
  const { me, can, teams, hasCalendar, toggleCalendar } = useStore();
  const later = useLater();

  const mine = (
    <Panel
      title={t("settings.mine")}
      extra={
        <Button size="xs" variant="default" onClick={later}>
          {t("common.edit")}
        </Button>
      }
    >
      <Details
        items={[
          [t("common.name"), userName(me.userId)],
          [t("settings.role"), can.name],
          [t("settings.team"), teams.find((x) => x.id === me.teamId)?.name],
          [t("settings.mailbox"), t("settings.connected")],
          [
            t("settings.calendar"),
            <Group gap="sm">
              {t(hasCalendar ? "settings.connected" : "settings.notConnected")}
              <Button size="compact-sm" variant="default" onClick={toggleCalendar}>
                {t(hasCalendar ? "settings.disconnect" : "settings.connect")}
              </Button>
            </Group>,
          ],
        ]}
      />
    </Panel>
  );
  const groups: { title: string; items: Section[] }[] = [
    {
      title: t("settings.groups.personal"),
      items: [{ key: "mine", label: t("settings.mine"), icon: CircleUser, content: mine }],
    },
    {
      title: t("settings.groups.business"),
      items: can.settings
        ? [
            {
              key: "business",
              label: t("business.profile"),
              icon: Building2,
              content: <ProfileSettings />,
            },
            {
              key: "enquiryTypes",
              label: t("enquiryType.title"),
              icon: ListChecks,
              content: <EnquiryTypeSettings />,
            },
            {
              key: "prices",
              label: t("price.title"),
              icon: Package,
              content: <PriceListSettings />,
            },
            {
              key: "billing",
              label: t("billing.title"),
              icon: Receipt,
              content: <BillingSettings />,
            },
            {
              key: "templates",
              label: t("template.title"),
              icon: MessageSquareText,
              content: <TemplateSettings />,
            },
            { key: "sources", label: t("settings.sources"), icon: Plug, content: <SourceSettings /> },
          ]
        : [],
    },
    {
      title: t("settings.groups.people"),
      items: [
        ...(can.members
          ? [
              {
                key: "members",
                label: t("settings.members"),
                icon: Users,
                content: <MembersPanel />,
              },
              { key: "teams", label: t("members.teams"), icon: Network, content: <TeamsPanel /> },
            ]
          : []),
        // Only an admin decides what roles can do, so nobody can give themselves more.
        ...(me.role === ADMIN
          ? [
              {
                key: "roles",
                label: t("members.roles"),
                icon: ShieldCheck,
                content: <RolesPanel />,
              },
            ]
          : []),
      ],
    },
    {
      title: t("settings.groups.steps"),
      items: can.settings
        ? [
            {
              key: "leads",
              label: t("lifecycle.lead"),
              icon: Funnel,
              content: <LeadLifecycle />,
            },
            {
              key: "projects",
              label: t("lifecycle.project"),
              icon: FolderKanban,
              content: <ProjectLifecycle />,
            },
            {
              key: "accounts",
              label: t("lifecycle.account"),
              icon: Tag,
              content: <AccountLifecycle />,
            },
          ]
        : [],
    },
  ].filter((group) => group.items.length > 0);
  const sections = groups.flatMap((group) => group.items);
  const current = sections.find((x) => x.key === section) ?? sections[0]!;

  // With nothing but the personal settings there is nothing to choose from.
  if (sections.length === 1)
    return (
      <>
        <PageHeader title={t("settings.title")} />
        <PageBody>{mine}</PageBody>
      </>
    );
  return (
    <div className="with-subnav">
      <nav className="subnav" aria-label={t("settings.title")}>
        <h1 className="subnav-title">{t("settings.title")}</h1>
        {groups.map((group) => (
          <div key={group.title}>
            <Text size="xs" fw={600} c="dimmed" px="lg" pt="md" pb={4}>
              {group.title}
            </Text>
            {group.items.map(({ key, label, icon: Icon }) => (
              <NavLink
                key={key}
                component={Link}
                to={`/settings/${key}`}
                className="nav-item"
                active={key === current.key}
                label={label}
                leftSection={<Icon size={18} />}
                w="auto"
                mx="sm"
                py={8}
              />
            ))}
          </div>
        ))}
      </nav>
      <div className="subnav-content">
        <PageBody>{current.content}</PageBody>
      </div>
    </div>
  );
}
