import { Anchor, Badge, Button, Group, Modal, ScrollArea, Stack, Text } from "@mantine/core";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";
import { useRetryMeetingCalendarSync } from "../api/generated/endpoints/meeting-controller/meeting-controller";
import type { MeetingResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDateTime } from "../shared/format";
import { MeetingSyncStatus } from "../work/MeetingSyncStatus";
import { refreshWork } from "../work/workCache";

/** Everything about one meeting of the calendar, with the actions its owner may take. */
export function MeetingDetails({
  meeting,
  onClose,
  onEdit,
  onResult,
}: {
  meeting: MeetingResponse | undefined;
  onClose: () => void;
  onEdit: (meeting: MeetingResponse) => void;
  onResult: (meeting: MeetingResponse) => void;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatDateTime = useFormatDateTime();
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

  return (
    <Modal
      opened={meeting !== undefined}
      onClose={onClose}
      title={t("calendar.open")}
      centered
      closeButtonProps={{ "aria-label": t("common.cancel") }}
    >
      {meeting && (
        <Stack gap="sm">
          <Group gap="xs" wrap="nowrap" align="flex-start">
            <Text fw={600} style={{ overflowWrap: "anywhere" }}>
              {meeting.title}
            </Text>
            <Badge size="sm" variant="light">
              {t(`meeting.types.${meeting.type}`)}
            </Badge>
            {meeting.state === "DONE" && (
              <Badge size="sm" variant="light" color="green">
                {t("calendar.done")}
              </Badge>
            )}
          </Group>
          <Detail label={t("meeting.starts")}>
            {formatDateTime(meeting.startsAt)} ·{" "}
            {t("meeting.minutes", { count: meeting.durationMinutes })}
          </Detail>
          {meeting.place !== undefined && (
            <Detail label={t("meeting.place")}>{meeting.place}</Detail>
          )}
          {meeting.customerName !== undefined && (
            <Detail label={t("meeting.customer")}>{meeting.customerName}</Detail>
          )}
          {(meeting.lead ?? meeting.project)?.name !== undefined && (
            <Detail label={t(meeting.lead !== undefined ? "calendar.lead" : "calendar.project")}>
              {(meeting.lead ?? meeting.project)?.name}
            </Detail>
          )}
          {meeting.owner !== undefined && (
            <Detail label={t("calendar.owner")}>{meeting.owner.name}</Detail>
          )}
          {meeting.attendees.length > 0 && (
            <Detail label={t("meeting.attendees")}>
              {/* Up to 50 people: a long list scrolls like the note */}
              <ScrollArea.Autosize mah={120} type="auto">
                <Text size="sm" style={{ overflowWrap: "anywhere" }}>
                  {meeting.attendees.join(", ")}
                </Text>
              </ScrollArea.Autosize>
            </Detail>
          )}
          {meeting.joinUrl?.startsWith("https://") === true && (
            <Anchor href={meeting.joinUrl} target="_blank" rel="noreferrer" size="sm">
              {t(meeting.type === "MEET" ? "meeting.joinMeet" : "meeting.joinTeams")}
            </Anchor>
          )}
          {meeting.note !== undefined && (
            <Detail label={t("meeting.note")}>
              {/* A long note scrolls inside the window instead of stretching it */}
              <ScrollArea.Autosize mah={200} type="auto">
                <Text size="sm" style={{ whiteSpace: "pre-wrap", overflowWrap: "anywhere" }}>
                  {meeting.note}
                </Text>
              </ScrollArea.Autosize>
            </Detail>
          )}
          <MeetingSyncStatus
            meeting={meeting}
            onRetry={() => {
              retrySync.mutate({ id: meeting.id });
            }}
            retrying={retrySync.isPending}
          />
          <Group mt="xs">
            <Anchor component={Link} to={recordPath(meeting)} size="sm">
              {t("calendar.openRecord")}
            </Anchor>
            {meeting.canEdit && meeting.state === "PLANNED" && (
              <>
                <Button
                  size="xs"
                  variant="light"
                  onClick={() => {
                    onResult(meeting);
                  }}
                >
                  {t("meeting.saveResult")}
                </Button>
                <Button
                  size="xs"
                  variant="default"
                  onClick={() => {
                    onEdit(meeting);
                  }}
                >
                  {t("common.edit")}
                </Button>
              </>
            )}
          </Group>
        </Stack>
      )}
    </Modal>
  );
}

function Detail({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div>
      <Text size="xs" c="dimmed">
        {label}
      </Text>
      {typeof children === "string" || Array.isArray(children) ? (
        <Text size="sm" style={{ overflowWrap: "anywhere" }}>
          {children}
        </Text>
      ) : (
        children
      )}
    </div>
  );
}

/** The most specific record of a meeting: its lead or project, else its customer. */
function recordPath(meeting: MeetingResponse): string {
  if (meeting.lead !== undefined) return `/leads/${meeting.lead.id}`;
  if (meeting.project !== undefined) return `/projects/${meeting.project.id}`;
  return `/customers/${meeting.customerId}`;
}
