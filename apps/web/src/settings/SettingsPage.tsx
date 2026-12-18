import { Alert, Card, Group, NavLink, Stack, Text, Title } from "@mantine/core";
import {
  Building2,
  FolderKanban,
  Funnel,
  ListChecks,
  type LucideIcon,
  Package,
  Plug,
  Receipt,
  Tag,
} from "lucide-react";
import type { ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { Link, useParams } from "react-router";
import { BillingSettings } from "./BillingSettings";
import { CompanyProfileSettings } from "./CompanyProfileSettings";
import { EnquiryTypeSettings } from "./EnquiryTypeSettings";
import { LeadSourceSettings } from "./LeadSourceSettings";
import { CustomerLifecycle, LeadLifecycle, ProjectLifecycle } from "./LifecycleSettings";
import { PriceListSettings } from "./PriceListSettings";
import { useMayManageSettings } from "./useMayManageSettings";

interface Section {
  key: string;
  labelKey:
    | "business.profile"
    | "enquiryType.title"
    | "price.title"
    | "billing.title"
    | "sources.title"
    | "lifecycle.lead"
    | "lifecycle.project"
    | "lifecycle.customer";
  icon: LucideIcon;
  content: ReactNode;
}

const groups: {
  labelKey: "settings.groups.business" | "settings.groups.steps";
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
];

const sections = groups.flatMap((group) => group.items);

/** Business settings, one section at a time, chosen in the menu on the left. */
export function SettingsPage() {
  const { t } = useTranslation();
  const { section } = useParams();
  const mayManage = useMayManageSettings();
  const current = sections.find((item) => item.key === section) ?? sections[0];

  if (!mayManage || current === undefined) {
    return (
      <Stack>
        <Title order={2}>{t("settings.title")}</Title>
        <Alert color="gray">{t("settings.noAccess")}</Alert>
      </Stack>
    );
  }
  return (
    <Group align="flex-start" gap="lg" wrap="nowrap">
      <nav aria-label={t("settings.title")} style={{ width: 230, flexShrink: 0 }}>
        <Title order={2} mb="sm">
          {t("settings.title")}
        </Title>
        {groups.map((group) => (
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
