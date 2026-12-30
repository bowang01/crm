import { ActionIcon, Alert, Group } from "@mantine/core";
import { Schedule, type ScheduleViewLevel } from "@mantine/schedule";
import { keepPreviousData } from "@tanstack/react-query";
import dayjs from "dayjs";
import { Plus } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useListMeetings } from "../api/generated/endpoints/meeting-controller/meeting-controller";
import type { MeetingResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useToday } from "../shared/format";
import { SectionCard } from "../shared/ui/SectionCard";
import { type MeetingDraft, dayDraft, slotDraft } from "../work/meetingDraft";
import { MeetingModal, MeetingResultModal } from "../work/MeetingModal";
import { MeetingDetails } from "./MeetingDetails";
import { useTenantTimeZone, wallClock } from "./tenantTime";

const PAGE_SIZE = 100;
const MEETING_COLORS = { SITE: "teal", TEAMS: "indigo", MEET: "cyan", PHONE: "orange" } as const;

/**
 * The member's own meetings by day, week, month or year, in the time zone of the business.
 * The layout is responsive: in a narrow column (the home page) or on a phone the month shows as a
 * compact grid with a dot per day that has meetings and the meetings of the chosen day below it.
 */
export function MeetingCalendar() {
  const { t } = useTranslation();
  const zone = useTenantTimeZone();
  const today = useToday()();
  const [date, setDate] = useState(today);
  const [view, setView] = useState<ScheduleViewLevel>("month");
  const [openId, setOpenId] = useState<string | number>();
  const [editing, setEditing] = useState<MeetingResponse | null>(null);
  const [resulting, setResulting] = useState<MeetingResponse | null>(null);
  const [creating, setCreating] = useState<MeetingDraft | null>(null);
  // The day chosen in the compact month view, where the "+" plans a meeting
  const [pickedDay, setPickedDay] = useState(today);

  // The visible period with a week on each side, because a month view also shows days of its neighbours
  const unit =
    view === "day" ? "day" : view === "week" ? "week" : view === "year" ? "year" : "month";
  const first = dayjs.tz(`${date} 00:00:00`, zone);
  const meetings = useListMeetings(
    {
      from: first.startOf(unit).subtract(7, "day").toISOString(),
      to: first.endOf(unit).add(7, "day").toISOString(),
      pageSize: PAGE_SIZE,
    },
    { query: { placeholderData: keepPreviousData } },
  );
  const items = meetings.data?.items ?? [];
  const open = items.find((meeting) => meeting.id === openId);

  return (
    <SectionCard title={t("calendar.title")}>
      {meetings.isError && (
        <Alert color="red" mb="md">
          {t(apiErrorKey(meetings.error))}
        </Alert>
      )}
      {meetings.data !== undefined && meetings.data.total > items.length && (
        <Alert color="yellow" mb="md">
          {t("calendar.tooMany", { shown: items.length, total: meetings.data.total })}
        </Alert>
      )}
      <Schedule
        date={date}
        onDateChange={(value) => {
          // The views hand back "YYYY-MM-DD HH:mm:ss" (the compact month view does when a day is
          // picked); keep only the day, the period above adds its own time
          setDate(value.slice(0, 10));
        }}
        layout="responsive"
        view={view}
        onViewChange={setView}
        events={items.map((meeting) => {
          const start = wallClock(meeting.startsAt, zone);
          return {
            id: meeting.id,
            title: meeting.title,
            start,
            end: dayjs(start).add(meeting.durationMinutes, "minute").format("YYYY-MM-DD HH:mm:ss"),
            color: meeting.state === "DONE" ? "gray" : MEETING_COLORS[meeting.type],
          };
        })}
        renderEventBody={(event) => (
          <>
            <strong>{dayjs(event.start).format("h:mm a")}</strong> {event.title}
          </>
        )}
        onEventClick={(event) => {
          setOpenId(event.id);
        }}
        // A click or a drag on a free slot plans a meeting at that time; in the month a day does
        onTimeSlotClick={({ slotStart, slotEnd }) => {
          setCreating(slotDraft(slotStart, slotEnd));
        }}
        withDragSlotSelect
        onSlotDragEnd={(rangeStart, rangeEnd) => {
          setCreating(slotDraft(rangeStart, rangeEnd));
        }}
        onDayClick={(day) => {
          if (view === "month") setCreating(dayDraft(day));
        }}
        mobileMonthViewProps={{
          onSelectedDateChange: (day) => {
            if (day !== null) setPickedDay(day);
          },
          renderHeader: ({ defaultHeader }) => (
            <Group justify="space-between" w="100%" wrap="nowrap">
              <Group justify="space-between" flex="1">
                {defaultHeader}
              </Group>
              <ActionIcon
                variant="light"
                size="lg"
                aria-label={t("calendar.newMeeting")}
                onClick={() => {
                  setCreating(dayDraft(pickedDay));
                }}
              >
                <Plus size={18} />
              </ActionIcon>
            </Group>
          ),
        }}
        dayViewProps={{
          startTime: "07:00:00",
          endTime: "20:00:00",
          slotLabelFormat: "h A",
          withAllDaySlot: false,
        }}
        weekViewProps={{
          startTime: "07:00:00",
          endTime: "20:00:00",
          slotLabelFormat: "h A",
          withAllDaySlots: false,
        }}
      />
      <MeetingDetails
        meeting={open}
        onClose={() => {
          setOpenId(undefined);
        }}
        onEdit={(meeting) => {
          setEditing(meeting);
          setOpenId(undefined);
        }}
        onResult={(meeting) => {
          setResulting(meeting);
          setOpenId(undefined);
        }}
      />
      {editing !== null && (
        <MeetingModal
          meeting={editing}
          onClose={() => {
            setEditing(null);
          }}
        />
      )}
      {creating !== null && (
        <MeetingModal
          initial={creating}
          onClose={() => {
            setCreating(null);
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
    </SectionCard>
  );
}
