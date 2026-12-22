import { Group, Text, Title } from "@mantine/core";
import type { ReactNode } from "react";

interface PageHeaderProps {
  title: ReactNode;
  /** One line under the title, such as the scope of the figures or a count. */
  description?: ReactNode;
  /** Buttons on the right, such as "New customer". */
  actions?: ReactNode;
  /** Something above the title, such as a back link. */
  above?: ReactNode;
}

/** The top of every page: title, an optional line under it and the page actions on the right. */
export function PageHeader({ title, description, actions, above }: PageHeaderProps) {
  return (
    <div>
      {above}
      <Group justify="space-between" align="flex-end" gap="md" wrap="wrap">
        <div style={{ minWidth: 0 }}>
          <Title order={2}>{title}</Title>
          {description !== undefined && (
            <Text size="sm" c="dimmed" mt={4}>
              {description}
            </Text>
          )}
        </div>
        {actions !== undefined && (
          <Group gap="xs" wrap="wrap">
            {actions}
          </Group>
        )}
      </Group>
    </div>
  );
}
