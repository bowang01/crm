import { Anchor, Group, Text } from "@mantine/core";
import { useTranslation } from "react-i18next";
import type { MeetingResponse } from "../api/generated/model";

const SYNC_ERRORS = ["RECONNECT_NEEDED", "REJECTED", "UNAVAILABLE", "INTERNAL_ERROR"] as const;

/** The error code of a failed calendar write, when it is one the page has a text for. */
function syncErrorKey(code: string | undefined): (typeof SYNC_ERRORS)[number] | undefined {
  return SYNC_ERRORS.find((known) => known === code);
}

/**
 * Whether the meeting is on its way to, or failed to reach, the owner's calendar (Outlook or Google;
 * docs/adr/0009, 0020). A failed one can be tried again by a member who may edit it.
 */
export function MeetingSyncStatus({
  meeting,
  onRetry,
  retrying = false,
}: {
  meeting: MeetingResponse;
  onRetry: () => void;
  /** While the retry is being sent, so it is not sent twice */
  retrying?: boolean;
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
        <Anchor
          component="button"
          type="button"
          size="xs"
          onClick={onRetry}
          disabled={retrying}
          c={retrying ? "dimmed" : undefined}
        >
          {t("meeting.sync.retry")}
        </Anchor>
      )}
    </Group>
  );
}
