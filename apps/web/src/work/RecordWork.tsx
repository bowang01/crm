import {
  Anchor,
  ActionIcon,
  Alert,
  Badge,
  Button,
  Card,
  Checkbox,
  Group,
  Loader,
  Menu,
  SimpleGrid,
  Stack,
  Text,
  Title,
} from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import {
  CalendarPlus,
  ClipboardCheck,
  Ellipsis,
  ListPlus,
  MessageSquarePlus,
  Pencil,
  Trash2,
} from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  useDeleteActivity,
  useListActivities,
} from "../api/generated/endpoints/activity-controller/activity-controller";
import {
  useChangeTaskStatus,
  useDeleteTask,
  useListTasks,
} from "../api/generated/endpoints/task-controller/task-controller";
import type { ActivityResponse, MeetingResponse, TaskResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDateTime, useFormatDay } from "../shared/format";
import {
  useDeleteMeeting,
  useListMeetings,
  useRetryMeetingCalendarSync,
} from "../api/generated/endpoints/meeting-controller/meeting-controller";
import { MessagesPanel } from "../messaging/MessagesPanel";
import { ActivityModal } from "./ActivityModal";
import { FilesPanel } from "./FilesPanel";
import { MeetingModal, MeetingResultModal } from "./MeetingModal";
import { TaskModal } from "./TaskModal";
import { type WorkSubject, refreshWork } from "./workCache";

interface PanelProps {
  subject: WorkSubject;
  /** Without the buttons to add something, for a page that has them elsewhere (ProjectActionRail). */
  readOnly?: boolean;
}

/** The tasks, meetings, activities and files of a customer, lead or project. */
export function RecordWork({ subject, readOnly = false }: PanelProps) {
  return (
    <Stack gap="md">
      <SimpleGrid cols={{ base: 1, md: 2 }}>
        <TaskPanel subject={subject} />
        <MeetingPanel subject={subject} readOnly={readOnly} />
      </SimpleGrid>
      <MessagesPanel subject={subject} readOnly={readOnly} />
      <ActivityPanel subject={subject} readOnly={readOnly} />
      <FilesPanel subject={subject} readOnly={readOnly} />
    </Stack>
  );
}

function PanelState({
  query,
  empty,
}: {
  query: {
    isPending: boolean;
    isError: boolean;
    error: unknown;
    refetch: () => unknown;
    data?: { items: unknown[]; total: number } | undefined;
  };
  empty: string | null;
}) {
  const { t } = useTranslation();
  if (query.isPending) return <Loader size="xs" aria-label={t("common.loading")} />;
  if (query.isError) {
    return (
      <Alert color="red">
        <Group justify="space-between">
          {t(apiErrorKey(query.error))}
          <Button size="xs" variant="default" onClick={() => void query.refetch()}>
            {t("common.retry")}
          </Button>
        </Group>
      </Alert>
    );
  }
  const shown = query.data?.items.length ?? 0;
  const total = query.data?.total ?? 0;
  if (total > shown) {
    return (
      <Text size="xs" c="dimmed" mb="xs">
        {t("common.moreRows", { shown, total })}
      </Text>
    );
  }
  return empty === null ? null : (
    <Text size="sm" c="dimmed">
      {empty}
    </Text>
  );
}

const SYNC_ERRORS = ["RECONNECT_NEEDED", "REJECTED", "UNAVAILABLE", "INTERNAL_ERROR"] as const;

/** The error code of a failed Outlook write, when it is one the page has a text for. */
function syncErrorKey(code: string | undefined): (typeof SYNC_ERRORS)[number] | undefined {
  return SYNC_ERRORS.find((known) => known === code);
}

/** Whether the meeting is on its way to, or failed to reach, the owner's Outlook (docs/adr/0009). */
function MeetingSyncStatus({
  meeting,
  onRetry,
}: {
  meeting: MeetingResponse;
  onRetry: () => void;
}) {
  const { t } = useTranslation();
  const state = meeting.calendarSyncState;
  if (state !== "PENDING" && state !== "SYNCING" && state !== "FAILED") return null;
  const error = syncErrorKey(meeting.calendarError);
  return (
    <Group gap="xs">
      <Text size="xs" c={state === "FAILED" ? "red" : "dimmed"}>
        {t(`meeting.sync.${state}`)}
        {error !== undefined && ` (${t(`meeting.sync.${error}`)})`}
      </Text>
      {state === "FAILED" && meeting.canEdit && (
        <Anchor component="button" type="button" size="xs" onClick={onRetry}>
          {t("meeting.sync.retry")}
        </Anchor>
      )}
    </Group>
  );
}

function MeetingPanel({ subject, readOnly = false }: PanelProps) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatDateTime = useFormatDateTime();
  const meetings = useListMeetings({ ...subject, pageSize: 100 });
  const [editing, setEditing] = useState<MeetingResponse | "new" | null>(null);
  const [resulting, setResulting] = useState<MeetingResponse | null>(null);
  const retrySync = useRetryMeetingCalendarSync({
    mutation: {
      onSuccess: () => {
        void refreshWork(queryClient);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const remove = useDeleteMeeting({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("common.deleted") });
        void refreshWork(queryClient);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const items = meetings.data?.items ?? [];

  return (
    <Card withBorder padding="lg">
      <Group justify="space-between" mb="md">
        <Title order={4}>{t("meeting.title")}</Title>
        {!readOnly && (
          <Button
            size="xs"
            variant="light"
            leftSection={<CalendarPlus size={14} />}
            onClick={() => {
              setEditing("new");
            }}
          >
            {t("meeting.plan")}
          </Button>
        )}
      </Group>
      <PanelState query={meetings} empty={items.length === 0 ? t("meeting.empty") : null} />
      <Stack gap="sm">
        {items.map((meeting) => (
          <Group key={meeting.id} justify="space-between" wrap="nowrap" align="flex-start">
            <div>
              <Group gap="xs">
                <Text size="sm" fw={500}>
                  {meeting.title}
                </Text>
                <Badge
                  size="xs"
                  variant="light"
                  color={meeting.state === "DONE" ? "green" : "blue"}
                >
                  {t(`meeting.types.${meeting.type}`)}
                </Badge>
              </Group>
              <Text size="xs" c="dimmed">
                {[
                  formatDateTime(meeting.startsAt),
                  t("meeting.minutes", { count: meeting.durationMinutes }),
                  meeting.place,
                  meeting.owner?.name,
                ]
                  .filter((part) => part !== undefined)
                  .join(" · ")}
              </Text>
              {meeting.joinUrl?.startsWith("https://") === true && (
                <Anchor href={meeting.joinUrl} target="_blank" rel="noreferrer" size="xs">
                  {t(meeting.type === "MEET" ? "meeting.joinMeet" : "meeting.joinTeams")}
                </Anchor>
              )}
              <MeetingSyncStatus
                meeting={meeting}
                onRetry={() => {
                  retrySync.mutate({ id: meeting.id });
                }}
              />
            </div>
            {meeting.canEdit && (
              <Menu position="bottom-end">
                <Menu.Target>
                  <ActionIcon
                    variant="subtle"
                    color="gray"
                    aria-label={t("common.actions", { name: meeting.title })}
                  >
                    <Ellipsis size={16} />
                  </ActionIcon>
                </Menu.Target>
                <Menu.Dropdown>
                  {meeting.state === "PLANNED" && (
                    <>
                      <Menu.Item
                        leftSection={<ClipboardCheck size={14} />}
                        onClick={() => {
                          setResulting(meeting);
                        }}
                      >
                        {t("meeting.saveResult")}
                      </Menu.Item>
                      <Menu.Item
                        leftSection={<Pencil size={14} />}
                        onClick={() => {
                          setEditing(meeting);
                        }}
                      >
                        {t("common.edit")}
                      </Menu.Item>
                    </>
                  )}
                  <Menu.Item
                    color="red"
                    leftSection={<Trash2 size={14} />}
                    onClick={() => {
                      modals.openConfirmModal({
                        title: t("meeting.deleteTitle", { title: meeting.title }),
                        children: <Text size="sm">{t("common.deleteText")}</Text>,
                        labels: { confirm: t("common.delete"), cancel: t("common.cancel") },
                        confirmProps: { color: "red" },
                        onConfirm: () => {
                          remove.mutate({ id: meeting.id });
                        },
                      });
                    }}
                  >
                    {t("common.delete")}
                  </Menu.Item>
                </Menu.Dropdown>
              </Menu>
            )}
          </Group>
        ))}
      </Stack>
      {editing !== null && (
        <MeetingModal
          subject={subject}
          {...(editing === "new" ? {} : { meeting: editing })}
          onClose={() => {
            setEditing(null);
          }}
        />
      )}
      {resulting !== null && (
        <MeetingResultModal
          meeting={resulting}
          onClose={() => {
            setResulting(null);
          }}
        />
      )}
    </Card>
  );
}

function TaskPanel({ subject }: { subject: WorkSubject }) {
  const { t } = useTranslation();
  const tasks = useListTasks({ ...subject, pageSize: 100 });
  const [editing, setEditing] = useState<TaskResponse | "new" | null>(null);
  const items = tasks.data?.items ?? [];

  return (
    <Card withBorder padding="lg">
      <Group justify="space-between" mb="md">
        <Title order={4}>{t("task.title")}</Title>
        <Button
          size="xs"
          variant="light"
          leftSection={<ListPlus size={14} />}
          onClick={() => {
            setEditing("new");
          }}
        >
          {t("task.add")}
        </Button>
      </Group>
      <PanelState query={tasks} empty={items.length === 0 ? t("task.empty") : null} />
      <Stack gap="sm">
        {items.map((task) => (
          <TaskItem
            key={task.id}
            task={task}
            onEdit={() => {
              setEditing(task);
            }}
          />
        ))}
      </Stack>
      {editing !== null && (
        <TaskModal
          subject={subject}
          {...(editing === "new" ? {} : { task: editing })}
          onClose={() => {
            setEditing(null);
          }}
        />
      )}
    </Card>
  );
}

/** One task: tick it to mark it done; the menu changes or deletes it for whoever may. */
export function TaskItem({
  task,
  onEdit,
  showRecord,
}: {
  task: TaskResponse;
  onEdit: () => void;
  /** Names the customer and lead or project; My tasks needs it, a record's own list does not. */
  showRecord?: boolean;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatDay = useFormatDay();
  const failed = {
    onError: (error: unknown) => {
      notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    },
  };
  const change = useChangeTaskStatus({
    mutation: {
      ...failed,
      onSuccess: () => {
        void refreshWork(queryClient);
      },
    },
  });
  const remove = useDeleteTask({
    mutation: {
      ...failed,
      onSuccess: () => {
        notifications.show({ color: "green", message: t("common.deleted") });
        void refreshWork(queryClient);
      },
    },
  });
  const done = task.status === "DONE";
  const record = [task.customerName, task.lead?.name, task.project?.name]
    .filter((name) => name !== undefined)
    .join(" · ");

  return (
    <Group justify="space-between" wrap="nowrap" align="flex-start">
      <Checkbox
        checked={done}
        disabled={change.isPending}
        aria-label={t("task.markDone", { title: task.title })}
        label={
          <div>
            <Text size="sm" td={done ? "line-through" : undefined} c={done ? "dimmed" : undefined}>
              {task.title}
            </Text>
            <Group gap="xs">
              {task.dueDate && (
                <Badge
                  size="xs"
                  variant="light"
                  color={
                    task.group === "OVERDUE" ? "red" : task.group === "TODAY" ? "orange" : "gray"
                  }
                >
                  {formatDay(task.dueDate)}
                </Badge>
              )}
              {task.assignee && (
                <Text size="xs" c="dimmed">
                  {task.assignee.name}
                </Text>
              )}
              {showRecord && record !== "" && (
                <Text size="xs" c="dimmed">
                  {record}
                </Text>
              )}
            </Group>
          </div>
        }
        onChange={() => {
          change.mutate({
            id: task.id,
            data: { status: done ? "OPEN" : "DONE", version: task.version },
          });
        }}
      />
      {task.canEdit && (
        <Menu position="bottom-end">
          <Menu.Target>
            <ActionIcon
              variant="subtle"
              color="gray"
              aria-label={t("common.actions", { name: task.title })}
            >
              <Ellipsis size={16} />
            </ActionIcon>
          </Menu.Target>
          <Menu.Dropdown>
            <Menu.Item leftSection={<Pencil size={14} />} onClick={onEdit}>
              {t("common.edit")}
            </Menu.Item>
            <Menu.Item
              color="red"
              leftSection={<Trash2 size={14} />}
              onClick={() => {
                modals.openConfirmModal({
                  title: t("task.deleteTitle", { title: task.title }),
                  children: <Text size="sm">{t("common.deleteText")}</Text>,
                  labels: { confirm: t("common.delete"), cancel: t("common.cancel") },
                  confirmProps: { color: "red" },
                  onConfirm: () => {
                    remove.mutate({ id: task.id });
                  },
                });
              }}
            >
              {t("common.delete")}
            </Menu.Item>
          </Menu.Dropdown>
        </Menu>
      )}
    </Group>
  );
}

/** What was logged on a record, newest first. */
export function ActivityPanel({ subject, readOnly = false }: PanelProps) {
  const { t } = useTranslation();
  const activities = useListActivities({ ...subject, pageSize: 100 });
  const [editing, setEditing] = useState<ActivityResponse | "new" | null>(null);
  const items = activities.data?.items ?? [];

  return (
    <Card withBorder padding="lg">
      <Group justify="space-between" mb="md">
        <Title order={4}>{t("activity.title")}</Title>
        {!readOnly && (
          <Button
            size="xs"
            variant="light"
            leftSection={<MessageSquarePlus size={14} />}
            onClick={() => {
              setEditing("new");
            }}
          >
            {t("activity.log")}
          </Button>
        )}
      </Group>
      <PanelState query={activities} empty={items.length === 0 ? t("activity.empty") : null} />
      <Stack gap="md">
        {items.map((activity) => (
          <ActivityItem
            key={activity.id}
            activity={activity}
            onEdit={() => {
              setEditing(activity);
            }}
          />
        ))}
      </Stack>
      {editing !== null && (
        <ActivityModal
          subject={subject}
          {...(editing === "new" ? {} : { activity: editing })}
          onClose={() => {
            setEditing(null);
          }}
        />
      )}
    </Card>
  );
}

function ActivityItem({ activity, onEdit }: { activity: ActivityResponse; onEdit: () => void }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatDateTime = useFormatDateTime();
  const remove = useDeleteActivity({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("common.deleted") });
        void refreshWork(queryClient);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  return (
    <div>
      <Group justify="space-between" wrap="nowrap">
        <Group gap="xs">
          <Badge size="sm" variant="light">
            {t(`activity.types.${activity.type}`)}
          </Badge>
          <Text size="xs" c="dimmed">
            {[formatDateTime(activity.occurredAt), activity.owner?.name]
              .filter((part) => part !== undefined)
              .join(" · ")}
          </Text>
        </Group>
        {activity.canEdit && (
          <Menu position="bottom-end">
            <Menu.Target>
              <ActionIcon
                variant="subtle"
                color="gray"
                aria-label={t("common.actions", { name: t(`activity.types.${activity.type}`) })}
              >
                <Ellipsis size={16} />
              </ActionIcon>
            </Menu.Target>
            <Menu.Dropdown>
              <Menu.Item leftSection={<Pencil size={14} />} onClick={onEdit}>
                {t("common.edit")}
              </Menu.Item>
              <Menu.Item
                color="red"
                leftSection={<Trash2 size={14} />}
                onClick={() => {
                  modals.openConfirmModal({
                    title: t("activity.deleteTitle"),
                    children: <Text size="sm">{t("common.deleteText")}</Text>,
                    labels: { confirm: t("common.delete"), cancel: t("common.cancel") },
                    confirmProps: { color: "red" },
                    onConfirm: () => {
                      remove.mutate({ id: activity.id });
                    },
                  });
                }}
              >
                {t("common.delete")}
              </Menu.Item>
            </Menu.Dropdown>
          </Menu>
        )}
      </Group>
      <Text size="sm" style={{ whiteSpace: "pre-wrap" }}>
        {activity.content}
      </Text>
    </div>
  );
}
