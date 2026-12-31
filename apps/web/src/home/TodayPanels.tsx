import { Alert, Anchor, Button, Group, Loader, Stack, Text } from "@mantine/core";
import { useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";
import { useListMeetings } from "../api/generated/endpoints/meeting-controller/meeting-controller";
import { useListTasks } from "../api/generated/endpoints/task-controller/task-controller";
import type { MeetingResponse, TaskResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDateTime, useToday } from "../shared/format";
import { SectionCard } from "../shared/ui/SectionCard";
import { MeetingResultModal } from "../work/MeetingModal";
import { TaskItem } from "../work/RecordWork";
import { TaskModal } from "../work/TaskModal";
import { startOfNextDay, startOfWeek, useTenantTimeZone } from "./tenantTime";

const CLOCK_MS = 60_000;
/** The home page lists the first tasks due (overdue first); My tasks has all of them. */
const TASKS_SHOWN = 5;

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

/** What is due now, one under the other: the tasks due and the meetings of this week still waiting for their result. */
export function TodayPanels() {
  return (
    <Stack gap="md">
      <TasksPanel />
      <MeetingResultsPanel />
    </Stack>
  );
}

/**
 * Planned meetings of this week (from Monday) that have ended without a result, so they can be closed
 * from the home page. Meetings ahead show in the calendar; this panel hides while there is nothing to record.
 */
function MeetingResultsPanel() {
  const { t } = useTranslation();
  const zone = useTenantTimeZone();
  const today = useToday()();
  const formatDateTime = useFormatDateTime();
  const [resulting, setResulting] = useState<MeetingResponse | null>(null);
  // Asked up to the end of today, so the list stays cached while a meeting of today ends
  const meetings = useListMeetings({
    state: "PLANNED",
    from: startOfWeek(today, zone),
    to: startOfNextDay(today, zone),
    pageSize: 100,
  });
  const now = useNow();
  const waiting = (meetings.data?.items ?? []).filter(
    (meeting) => new Date(meeting.startsAt).getTime() + meeting.durationMinutes * 60_000 < now,
  );

  if (meetings.isError) {
    return (
      <SectionCard title={t("home.needResult")}>
        <Alert color="red">{t(apiErrorKey(meetings.error))}</Alert>
      </SectionCard>
    );
  }
  if (waiting.length === 0) {
    return null;
  }
  return (
    <SectionCard title={`${t("home.needResult")} (${waiting.length})`}>
      <Stack gap="sm">
        {waiting.map((meeting) => (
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
            {meeting.canEdit && (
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
        ))}
      </Stack>
      {resulting !== null && (
        <MeetingResultModal
          meeting={resulting}
          onClose={() => {
            setResulting(null);
          }}
        />
      )}
    </SectionCard>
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
    <SectionCard
      title={`${t("home.tasksDue")} (${due.length})`}
      aside={
        <Anchor component={Link} to="/tasks" size="sm">
          {t("home.allTasks")}
        </Anchor>
      }
    >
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
          {due.slice(0, TASKS_SHOWN).map((task) => (
            <TaskItem
              key={task.id}
              task={task}
              showRecord
              onEdit={() => {
                setEditing(task);
              }}
            />
          ))}
          {due.length > TASKS_SHOWN && (
            <Anchor component={Link} to="/tasks" size="sm">
              {t("home.moreTasks", { count: due.length - TASKS_SHOWN })}
            </Anchor>
          )}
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
    </SectionCard>
  );
}
