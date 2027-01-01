import { Alert, Card, Group, NavLink, Select, Stack, Text, Title } from "@mantine/core";
import type { LucideIcon } from "lucide-react";
import type { ReactNode } from "react";
import { Link, useNavigate, useParams } from "react-router";
import { useIsMobile, useIsNarrow } from "../responsive";
import { PageHeader } from "./PageHeader";

export interface PageSection {
  key: string;
  label: string;
  icon: LucideIcon;
  content: ReactNode;
}

export interface PageSectionGroup {
  label: string;
  items: PageSection[];
}

/**
 * A page of sections, one at a time, chosen in a menu on the left (a list above it on narrow screens); the
 * section is the route's :section, the first one when left out. The groups hold only the sections the member
 * may open; a group's label shows only when there are several.
 */
export function SectionedPage(props: {
  title: string;
  /** Path of the page, such as /settings; a section opens at basePath/key. */
  basePath: string;
  groups: PageSectionGroup[];
  /** Shown when no section opens for the member. */
  noAccess: string;
  /** Label of the section list on narrow screens. */
  sectionLabel: string;
}) {
  const { section } = useParams();
  const navigate = useNavigate();
  const isMobile = useIsMobile();
  // Below 992px the menu does not fit beside the section, so it becomes a list above it
  const compact = useIsNarrow();
  const groups = props.groups.filter((group) => group.items.length > 0);
  const sections = groups.flatMap((group) => group.items);
  const current = sections.find((item) => item.key === section) ?? sections[0];
  const grouped = groups.length > 1;

  if (current === undefined) {
    return (
      <Stack>
        <Title order={2}>{props.title}</Title>
        <Alert color="gray">{props.noAccess}</Alert>
      </Stack>
    );
  }
  if (compact) {
    const options = (items: PageSection[]) =>
      items.map((item) => ({ value: item.key, label: item.label }));
    return (
      <Stack gap="lg">
        <PageHeader title={props.title} />
        <Select
          aria-label={props.sectionLabel}
          value={current.key}
          allowDeselect={false}
          comboboxProps={{ withinPortal: true }}
          onChange={(key) => {
            if (key !== null) void navigate(`${props.basePath}/${key}`);
          }}
          data={
            grouped
              ? groups.map((group) => ({ group: group.label, items: options(group.items) }))
              : options(sections)
          }
        />
        <Card withBorder padding={isMobile ? "md" : "lg"}>
          {current.content}
        </Card>
      </Stack>
    );
  }
  return (
    <Group align="flex-start" gap="lg" wrap="nowrap">
      <nav aria-label={props.title} style={{ width: 230, flexShrink: 0 }}>
        <Title order={2} mb="sm">
          {props.title}
        </Title>
        {groups.map((group) => (
          <div key={group.label}>
            {grouped && (
              <Text size="xs" fw={600} c="dimmed" pt="md" pb={4}>
                {group.label}
              </Text>
            )}
            {group.items.map(({ key, label, icon: Icon }) => (
              <NavLink
                key={key}
                component={Link}
                to={`${props.basePath}/${key}`}
                active={key === current.key}
                label={label}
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
