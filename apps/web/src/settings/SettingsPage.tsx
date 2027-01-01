import {
  Building2,
  FolderKanban,
  Funnel,
  Inbox,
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
} from "lucide-react";
import type { ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { Permission } from "../api/generated/model";
import { useIsAdmin, useMay } from "../shared/permissions/useMay";
import { SectionedPage } from "../shared/ui/SectionedPage";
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
import { XeroSettings } from "./XeroSettings";
import { Stack } from "@mantine/core";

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
    | "privacyRequest.title";
  icon: LucideIcon;
  content: ReactNode;
  /** "ADMIN": only admins; left out it needs the business settings switch. */
  permission?: "ADMIN";
}

const groups: {
  labelKey: "settings.groups.business" | "settings.groups.steps" | "settings.groups.data";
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

/** Business settings: the configuration of the business. Members, teams and roles are on the Team page. */
export function SettingsPage() {
  const { t } = useTranslation();
  const may = useMay();
  const isAdmin = useIsAdmin();
  const opens = (item: Section) =>
    item.permission === "ADMIN" ? isAdmin : may(Permission.MANAGE_SETTINGS);
  return (
    <SectionedPage
      title={t("settings.title")}
      basePath="/settings"
      noAccess={t("settings.noAccess")}
      sectionLabel={t("settings.section")}
      groups={groups.map((group) => ({
        label: t(group.labelKey),
        items: group.items
          .filter(opens)
          .map(({ labelKey, ...item }) => ({ ...item, label: t(labelKey) })),
      }))}
    />
  );
}
