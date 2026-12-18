import { Card, Group, Stack, Text, Title } from "@mantine/core";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";
import { formatMoney, formatWholeMoney } from "../format";
import type { Project } from "../model";
import { userName, useStore } from "../store";
import { toast } from "../toast";
import { Count, Muted, NameAvatar } from "../ui";
import { DueDate } from "./Projects";

/** The statuses as columns. A project can be dragged to any of them. */
export function ProjectBoard({ rows }: { rows: Project[] }) {
  const { t } = useTranslation();
  const { projectStages, setProjectStatus, accountName } = useStore();
  const [dragged, setDragged] = useState<Project>();

  return (
    <>
      <p className="hint">{t("project.boardHint")}</p>
      <div className="board">
        {projectStages.map((column) => {
          const cards = rows.filter((p) => p.status === column.id);
          const total = cards.reduce((sum, p) => sum + (p.amount ?? 0), 0);
          const canDrop = dragged !== undefined && dragged.status !== column.id;
          return (
            <section
              key={column.id}
              className={`board-column ${canDrop ? "ok" : ""}`}
              aria-label={column.name}
              onDragOver={(e) => canDrop && e.preventDefault()}
              onDrop={(e) => {
                e.preventDefault();
                if (dragged && canDrop) {
                  setProjectStatus(dragged.id, column.id);
                  toast.success(t("project.statusChanged", { status: column.name }));
                }
                setDragged(undefined);
              }}
            >
              <Group justify="space-between" mb="sm" mih={24} gap={4}>
                <Group gap={6}>
                  <Title order={2} fz="sm">
                    {column.name}
                  </Title>
                  <Count value={cards.length} />
                </Group>
                {total > 0 && (
                  <Text size="sm" className="number">
                    {formatWholeMoney(total)}
                  </Text>
                )}
              </Group>
              <Stack gap="xs">
                {cards.length === 0 && (
                  <Text size="sm" c="dimmed">
                    {t("project.noneHere")}
                  </Text>
                )}
                {cards.map((p) => (
                  <Card
                    key={p.id}
                    padding="sm"
                    radius="md"
                    className="lead-card"
                    draggable
                    onDragStart={(e) => {
                      e.dataTransfer.setData("text/plain", p.id);
                      e.dataTransfer.effectAllowed = "move";
                      setDragged(p);
                    }}
                    onDragEnd={() => setDragged(undefined)}
                  >
                    <Stack gap={4} align="flex-start" fz="sm">
                      <Text
                        component={Link}
                        to={`/projects/${p.id}`}
                        draggable={false}
                        inherit
                        fw={600}
                        c="var(--mantine-color-anchor)"
                      >
                        {p.name}
                      </Text>
                      <Muted>{accountName(p.accountId)}</Muted>
                    </Stack>
                    <Group justify="space-between" align="flex-end" mt="xs" wrap="nowrap">
                      <div>
                        {p.amount !== undefined && (
                          <Text size="sm" fw={600} className="number">
                            {formatMoney(p.amount)}
                          </Text>
                        )}
                        {p.dueDate && (
                          <Text size="xs" c="dimmed">
                            {t("project.due")} <DueDate project={p} />
                          </Text>
                        )}
                      </div>
                      <span title={userName(p.ownerId)}>
                        <NameAvatar name={userName(p.ownerId)} size={26} />
                      </span>
                    </Group>
                  </Card>
                ))}
              </Stack>
            </section>
          );
        })}
      </div>
    </>
  );
}
