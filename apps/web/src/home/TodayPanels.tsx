import {
  Alert,
  Anchor,
  Button,
  Card,
  Group,
  Loader,
  SimpleGrid,
  Stack,
  Text,
  Title,
} from "@mantine/core";
import { useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";
import { useListMeetings } from "../api/generated/endpoints/meeting-controller/meeting-controller";
import { useListTasks } from "../api/generated/endpoints/task-controller/task-controller";
import type { MeetingResponse, TaskResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDateTime, useToday } from "../shared/format";
import { MeetingResultModal } from "../work/MeetingModal";
import { TaskItem } from "../work/RecordWork";
import { TaskModal } from "../work/TaskModal";
import { startOfNextDay, useTenantTimeZone } from "./tenantTime";

const CLOCK_MS = 60_000;

/** The current time, read again every minute so a meeting that has ended moves to "waiting for a result". */
function useNow(): number {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const timer = setInterval(() => {
      setNow(Date.now());
    }, CLOCK_MS);
    return () => {
      clearInterval(timer);
    };
  }, []);
  return now;
}

/** What is due now: the meetings of today (and those still waiting for their result) and the tasks due. */
export function TodayPanels() {
  return (
    <SimpleGrid cols={{ base: 1, md: 2 }}>
      <MeetingsPanel />
      <TasksPanel />
    </SimpleGrid>
  );
}

function MeetingsPanel() {
  const { t } = useTranslation();
  const zone = useTenantTimeZone();
  const today = useToday()();
  const formatDateTime = useFormatDateTime();
  const [resulting, setResulting] = useState<MeetingResponse | null>(null);
  // Planned meetings that start before the end of today: today's, and older ones without a result yet
  const endOfToday = startOfNextDay(today, zone);
  const meetings = useListMeetings({ state: "PLANNED", to: endOfToday, pageSize: 100 });
  const now = useNow();
  const items = meetings.data?.items ?? [];
  const waiting = items.filter(
    (meeting) => new Date(meeting.startsAt).getTime() + meeting.durationMinutes * 60_000 < now,
  );
  const ahead = items.filter((meeting) => !waiting.includes(meeting));

  const row = (meeting: MeetingResponse) => (
    <Group key={meeting.id} justify="space-between" wrap="nowrap" align="flex-start">
      <div>
        <Text size="sm" fw={500}>
          {meeting.title}
        </Text>
        <Text size="xs" c="dimmed">
          {[formatDateTime(meeting.startsAt), meeting.place, meeting.customerName]
            .filter((part) => part !== undefined)
            .join(" · ")}
        </Text>
      </div>
      {meeting.canEdit && waiting.includes(meeting) && (
        <Button
          size="xs"
          variant="light"
          onClick={() => {
            setResulting(meeting);
          }}
        >
          {t("meeting.saveResult")}
        </Button>
      )}
    </Group>
  );

  return (
    <Card withBorder radius="md" padding="lg">
      <Title order={4} mb="md">
        {t("home.meetingsToday")} ({ahead.length})
      </Title>
      {meetings.isPending ? (
        <Loader size="xs" aria-label={t("common.loading")} />
      ) : meetings.isError ? (
        <Alert color="red">{t(apiErrorKey(meetings.error))}</Alert>
      ) : (
        <Stack gap="sm">
          {ahead.length === 0 && (
            <Text size="sm" c="dimmed">
              {t("home.noMeetingsToday")}
            </Text>
          )}
          {ahead.map(row)}
          {waiting.length > 0 && (
            <>
              <Text size="sm" fw={600} c="orange" mt="sm">
                {t("home.needResult")} ({waiting.length})
              </Text>
              {waiting.map(row)}
            </>
          )}
        </Stack>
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

function TasksPanel() {
  const { t } = useTranslation();
  const tasks = useListTasks({ status: "OPEN", pageSize: 100 });
  const [editing, setEditing] = useState<TaskResponse | null>(null);
  const due = (tasks.data?.items ?? []).filter(
    (task) => task.group === "OVERDUE" || task.group === "TODAY",
  );

  return (
    <Card withBorder radius="md" padding="lg">
      <Group justify="space-between" mb="md">
        <Title order={4}>
          {t("home.tasksDue")} ({due.length})
        </Title>
        <Anchor component={Link} to="/tasks" size="sm">
          {t("home.allTasks")}
        </Anchor>
      </Group>
      {tasks.isPending ? (
        <Loader size="xs" aria-label={t("common.loading")} />
      ) : tasks.isError ? (
        <Alert color="red">{t(apiErrorKey(tasks.error))}</Alert>
      ) : due.length === 0 ? (
        <Text size="sm" c="dimmed">
          {t("home.noTasks")}
        </Text>
      ) : (
        <Stack gap="sm">
          {due.map((task) => (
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
      {editing !== null && (
        <TaskModal
          task={editing}
          onClose={() => {
            setEditing(null);
          }}
        />
      )}
    </Card>
  );
}
