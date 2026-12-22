import { Box, Card, Group, Text, Title } from "@mantine/core";
import type { ReactNode } from "react";

interface SectionCardProps {
  title: ReactNode;
  /** A short note or link on the right of the title, such as "excl. GST". */
  aside?: ReactNode;
  children: ReactNode;
}

/** A white panel with a title bar, used for the blocks of the home page and detail pages. */
export function SectionCard({ title, aside, children }: SectionCardProps) {
  return (
    <Card withBorder padding={0}>
      <Group
        justify="space-between"
        wrap="nowrap"
        px={{ base: "md", sm: "lg" }}
        py="md"
        style={{ borderBottom: "1px solid var(--mantine-color-default-border)" }}
      >
        <Title order={4}>{title}</Title>
        {aside !== undefined && (
          <Text component="div" size="xs" c="dimmed">
            {aside}
          </Text>
        )}
      </Group>
      <Box p={{ base: "md", sm: "lg" }}>{children}</Box>
    </Card>
  );
}
