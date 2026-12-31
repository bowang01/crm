import { Alert, Anchor, Button, Card, Group, Loader, Stack, Text, Title } from "@mantine/core";
import { SquareCheckBig } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useListTasks } from "../api/generated/endpoints/task-controller/task-controller";
import type { TaskResponse, TaskResponseGroup } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { PageHeader } from "../shared/ui/PageHeader";
import { TaskItem } from "./RecordWork";
import { TaskModal } from "./TaskModal";

const GROUPS: TaskResponseGroup[] = ["OVERDUE", "TODAY", "WEEK", "LATER", "NONE"];

/** The tasks assigned to the member: overdue, today, the next 7 days, later and without a date. */
export function MyTasksPage() {
  const { t } = useTranslation();
  const open = useListTasks({ status: "OPEN", pageSize: 100 });
  const [showDone, setShowDone] = useState(false);
  const done = useListTasks({ status: "DONE", pageSize: 100 }, { query: { enabled: showDone } });
  const [editing, setEditing] = useState<TaskResponse | null>(null);
  const items = open.data?.items ?? [];

  return (
    <Stack gap="lg">
      <PageHeader title={t("nav.tasks")} />
      {open.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : open.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(open.error))}
            <Button size="xs" variant="default" onClick={() => void open.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : items.length === 0 ? (
        <Card withBorder padding="xl">
          <Group justify="center" gap="xs">
            <SquareCheckBig size={20} />
            <Text c="dimmed">{t("task.nothingOpen")}</Text>
          </Group>
        </Card>
      ) : null}
      {GROUPS.map((group) => {
        const tasks = items.filter((task) => task.group === group);
        return tasks.length === 0 ? null : (
          <Card key={group} withBorder padding="lg">
            <Title order={4} mb="md" c={group === "OVERDUE" ? "red" : undefined}>
              {t(`task.groups.${group}`)} ({tasks.length})
            </Title>
            <Stack gap="sm">
              {tasks.map((task) => (
                <TaskItem
                  key={task.id}
                  task={task}
                  showRecord
                  onEdit={() => {
                    setEditing(task);
                  }}
                />
              ))}
            </Stack>
          </Card>
        );
      })}
      <div>
        <Anchor
          component="button"
          type="button"
          size="sm"
          onClick={() => {
            setShowDone(!showDone);
          }}
        >
          {showDone ? t("task.hideDone") : t("task.showDone")}
        </Anchor>
      </div>
      {showDone && (
        <Card withBorder padding="lg">
          <Title order={4} mb="md">
            {t("task.done")}
          </Title>
          {done.isPending ? (
            <Loader size="xs" aria-label={t("common.loading")} />
          ) : (done.data?.items ?? []).length === 0 ? (
            <Text size="sm" c="dimmed">
              {t("task.noneDone")}
            </Text>
          ) : (
            <Stack gap="sm">
              {(done.data?.items ?? []).map((task) => (
                <TaskItem
                  key={task.id}
                  task={task}
                  showRecord
                  onEdit={() => {
                    setEditing(task);
                  }}
                />
              ))}
            </Stack>
          )}
        </Card>
      )}
      {editing !== null && (
        <TaskModal
          task={editing}
          onClose={() => {
            setEditing(null);
          }}
        />
      )}
    </Stack>
  );
}
