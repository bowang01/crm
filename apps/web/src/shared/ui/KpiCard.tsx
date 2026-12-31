import { Card, Group, Text, ThemeIcon } from "@mantine/core";
import type { LucideIcon } from "lucide-react";
import type { ReactNode } from "react";

interface KpiCardProps {
  label: string;
  value: ReactNode;
  /** The line under the figure, such as how many leads it covers. */
  note?: ReactNode;
  icon: LucideIcon;
  /** A Mantine colour for the icon tile. */
  color?: string;
  /** A link or button at the foot, such as "Open the pool". */
  footer?: ReactNode;
}

/** One headline figure on a dashboard: label, value, a note and an icon. */
export function KpiCard({ label, value, note, icon: Icon, color = "blue", footer }: KpiCardProps) {
  return (
    <Card withBorder>
      <Group justify="space-between" align="flex-start" wrap="nowrap" gap="sm">
        <Text size="sm" c="dimmed" fw={500}>
          {label}
        </Text>
        <ThemeIcon variant="light" color={color} size={36} radius="md">
          <Icon size={18} strokeWidth={1.75} />
        </ThemeIcon>
      </Group>
      <Text
        className="crm-figure"
        fz={28}
        fw={600}
        lh={1.2}
        mt={4}
        style={{ letterSpacing: "-0.02em" }}
      >
        {value}
      </Text>
      {note !== undefined && (
        <Text size="xs" c="dimmed" mt={6}>
          {note}
        </Text>
      )}
      {footer !== undefined && (
        <Text component="div" size="sm" mt="sm">
          {footer}
        </Text>
      )}
    </Card>
  );
}
