import { Card, Modal } from "@mantine/core";
import { Schedule, type ScheduleViewLevel } from "@mantine/schedule";
import dayjs from "dayjs";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useTime } from "./format";
import { MEETING_COLORS, MeetingItem, MeetingModal } from "./meetings";
import { useStore } from "./store";

/** The user's meetings by day, week, month or year. */
export function MeetingCalendar() {
  const { t } = useTranslation();
  const time = useTime();
  const { meetings, me, pageState } = useStore();
  const [date, setDate] = useState(time.today());
  const [view, setView] = useState<ScheduleViewLevel>("month");
  const [newAt, setNewAt] = useState<string>();
  const [openId, setOpenId] = useState<string | number>();

  const mine = pageState === "empty" ? [] : meetings.filter((m) => m.ownerId === me.userId);
  // Gone once it is cancelled, which also closes the dialog.
  const open = mine.find((m) => m.id === openId);
  const clock = (value: string | Date) => dayjs(value).format("h:mm a");

  return (
    <Card mb="md">
      <Schedule
        date={date}
        onDateChange={setDate}
        view={view}
        onViewChange={setView}
        events={mine.map((m) => {
          const start = time.wallClock(m.startsAt);
          return {
            id: m.id,
            title: m.title,
            start,
            end: dayjs(start).add(m.minutes, "minute").format("YYYY-MM-DD HH:mm:ss"),
            color: m.isDone ? "gray" : MEETING_COLORS[m.type],
          };
        })}
        renderEventBody={(event) => (
          <>
            <strong>{clock(event.start)}</strong> {event.title}
          </>
        )}
        onEventClick={(event) => setOpenId(event.id)}
        onTimeSlotClick={({ slotStart }) => setNewAt(slotStart)}
        onDayClick={(day) => {
          if (view === "month") {
            setNewAt(`${day} 10:00:00`);
            return;
          }
          setDate(day);
          setView("day");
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
      <Modal
        opened={open !== undefined}
        onClose={() => setOpenId(undefined)}
        title={t("meeting.one")}
        closeButtonProps={{ "aria-label": t("common.close") }}
      >
        {open && (
          <ul>
            <MeetingItem meeting={open} detailed />
          </ul>
        )}
      </Modal>
      {newAt && <MeetingModal startsAt={newAt} onClose={() => setNewAt(undefined)} />}
    </Card>
  );
}
