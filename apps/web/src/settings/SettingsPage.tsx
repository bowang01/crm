import { Alert, Card, Group, NavLink, Select, Stack, Text, Title } from "@mantine/core";
import {
  Building2,
  FolderKanban,
  Funnel,
  Inbox,
  KeyRound,
  Landmark,
  ListChecks,
  type LucideIcon,
  Megaphone,
  Package,
  MessageSquareText,
  Plug,
  Receipt,
  ShieldCheck,
  Star,
  Upload,
  Tag,
  Users,
} from "lucide-react";
import type { ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { Link, useNavigate, useParams } from "react-router";
import { Permission } from "../api/generated/model";
import { useIsAdmin, useMay } from "../shared/permissions/useMay";
import { useIsMobile, useIsNarrow } from "../shared/responsive";
import { PageHeader } from "../shared/ui/PageHeader";
import { BillingSettings } from "./BillingSettings";
import { CompanyProfileSettings } from "./CompanyProfileSettings";
import { DeliverySettings } from "./DeliverySettings";
import { EnquiryTypeSettings } from "./EnquiryTypeSettings";
import { ImportSettings } from "./ImportSettings";
import { InboxAddressSettings } from "./InboxAddressSettings";
import { MailboxSettings } from "./MailboxSettings";
import { LeadSourceSettings } from "./LeadSourceSettings";
import { MetaSettings } from "./MetaSettings";
import { MessageTemplateSettings } from "../messaging/MessageTemplateSettings";
import { CustomerLifecycle, LeadLifecycle, ProjectLifecycle } from "./LifecycleSettings";
import { PriceListSettings } from "./PriceListSettings";
import { PrivacySettings } from "./PrivacySettings";
import { MemberSettings } from "./MemberSettings";
import { RoleSettings } from "./RoleSettings";
import { XeroSettings } from "./XeroSettings";

interface Section {
  key: string;
  labelKey:
    | "business.profile"
    | "enquiryType.title"
    | "price.title"
    | "billing.title"
    | "sources.title"
    | "messageTemplate.title"
    | "inboxSettings.tab"
    | "inboxSettings.title"
    | "invoicing.title"
    | "meta.title"
    | "deliverySettings.title"
    | "lifecycle.lead"
    | "lifecycle.project"
    | "lifecycle.customer"
    | "import.title"
    | "privacyRequest.title"
    | "members.title"
    | "roles.title";
  icon: LucideIcon;
  content: ReactNode;
  /** The feature block that opens it; left out it is business settings. "ADMIN": only admins. */
  permission?: Permission | "ADMIN";
}

const groups: {
  labelKey:
    | "settings.groups.business"
    | "settings.groups.team"
    | "settings.groups.steps"
    | "settings.groups.data";
  items: Section[];
}[] = [
  {
    labelKey: "settings.groups.business",
    items: [
      {
        key: "business",
        labelKey: "business.profile",
        icon: Building2,
        content: <CompanyProfileSettings />,
      },
      {
        key: "enquiry-types",
        labelKey: "enquiryType.title",
        icon: ListChecks,
        content: <EnquiryTypeSettings />,
      },
      { key: "prices", labelKey: "price.title", icon: Package, content: <PriceListSettings /> },
      { key: "billing", labelKey: "billing.title", icon: Receipt, content: <BillingSettings /> },
      { key: "sources", labelKey: "sources.title", icon: Plug, content: <LeadSourceSettings /> },
      { key: "meta", labelKey: "meta.title", icon: Megaphone, content: <MetaSettings /> },
      {
        key: "inbox",
        labelKey: "inboxSettings.tab",
        icon: Inbox,
        content: (
          <Stack gap="xl">
            <MailboxSettings />
            <InboxAddressSettings />
          </Stack>
        ),
      },
      { key: "xero", labelKey: "invoicing.title", icon: Landmark, content: <XeroSettings /> },
      {
        key: "reviews",
        labelKey: "deliverySettings.title",
        icon: Star,
        content: <DeliverySettings />,
      },
      {
        key: "templates",
        labelKey: "messageTemplate.title",
        icon: MessageSquareText,
        content: <MessageTemplateSettings />,
      },
    ],
  },
  {
    labelKey: "settings.groups.team",
    items: [
      {
        key: "members",
        labelKey: "members.title",
        icon: Users,
        content: <MemberSettings />,
        permission: Permission.MANAGE_MEMBERS,
      },
      {
        key: "roles",
        labelKey: "roles.title",
        icon: KeyRound,
        content: <RoleSettings />,
        permission: "ADMIN",
      },
    ],
  },
  {
    labelKey: "settings.groups.steps",
    items: [
      { key: "leads", labelKey: "lifecycle.lead", icon: Funnel, content: <LeadLifecycle /> },
      {
        key: "projects",
        labelKey: "lifecycle.project",
        icon: FolderKanban,
        content: <ProjectLifecycle />,
      },
      {
        key: "customers",
        labelKey: "lifecycle.customer",
        icon: Tag,
        content: <CustomerLifecycle />,
      },
    ],
  },
  {
    labelKey: "settings.groups.data",
    items: [
      { key: "import", labelKey: "import.title", icon: Upload, content: <ImportSettings /> },
      {
        key: "privacy",
        labelKey: "privacyRequest.title",
        icon: ShieldCheck,
        content: <PrivacySettings />,
        permission: "ADMIN",
      },
    ],
  },
];

/** Business settings, one section at a time, chosen in the menu on the left. */
export function SettingsPage() {
  const { t } = useTranslation();
  const { section } = useParams();
  const may = useMay();
  const isAdmin = useIsAdmin();
  const opens = (item: Section) =>
    item.permission === "ADMIN" ? isAdmin : may(item.permission ?? Permission.MANAGE_SETTINGS);
  const visibleGroups = groups
    .map((group) => ({ ...group, items: group.items.filter(opens) }))
    .filter((group) => group.items.length > 0);
  const sections = visibleGroups.flatMap((group) => group.items);
  const current = sections.find((item) => item.key === section) ?? sections[0];
  const navigate = useNavigate();
  const isMobile = useIsMobile();
  // Below 992px the menu does not fit beside the section, so it becomes a list above it
  const compact = useIsNarrow();

  if (current === undefined) {
    return (
      <Stack>
        <Title order={2}>{t("settings.title")}</Title>
        <Alert color="gray">{t("settings.noAccess")}</Alert>
      </Stack>
    );
  }
  if (compact) {
    return (
      <Stack gap="lg">
        <PageHeader title={t("settings.title")} />
        <Select
          aria-label={t("settings.section")}
          value={current.key}
          allowDeselect={false}
          comboboxProps={{ withinPortal: true }}
          onChange={(key) => {
            if (key !== null) void navigate(`/settings/${key}`);
          }}
          data={visibleGroups.map((group) => ({
            group: t(group.labelKey),
            items: group.items.map((item) => ({ value: item.key, label: t(item.labelKey) })),
          }))}
        />
        <Card withBorder padding={isMobile ? "md" : "lg"}>
          {current.content}
        </Card>
      </Stack>
    );
  }
  return (
    <Group align="flex-start" gap="lg" wrap="nowrap">
      <nav aria-label={t("settings.title")} style={{ width: 230, flexShrink: 0 }}>
        <Title order={2} mb="sm">
          {t("settings.title")}
        </Title>
        {visibleGroups.map((group) => (
          <div key={group.labelKey}>
            <Text size="xs" fw={600} c="dimmed" pt="md" pb={4}>
              {t(group.labelKey)}
            </Text>
            {group.items.map(({ key, labelKey, icon: Icon }) => (
              <NavLink
                key={key}
                component={Link}
                to={`/settings/${key}`}
                active={key === current.key}
                label={t(labelKey)}
                leftSection={<Icon size={18} />}
                py={8}
              />
            ))}
          </div>
        ))}
      </nav>
      <Card withBorder padding="lg" style={{ flex: 1, minWidth: 0 }}>
        {current.content}
      </Card>
    </Group>
  );
}
