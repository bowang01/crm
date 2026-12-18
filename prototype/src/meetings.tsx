import {
  ActionIcon,
  Alert,
  Badge,
  Button,
  Group,
  Menu,
  SegmentedControl,
  Select,
  TagsInput,
  Text,
  Textarea,
  TextInput,
  ThemeIcon,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { modals } from "@mantine/modals";
import dayjs from "dayjs";
import { EllipsisVertical, Info, type LucideIcon, MapPin, Phone, Plus, Video } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { DateTimeField, FormModal, opt, useRules } from "./forms";
import { useTime } from "./format";
import { SubjectField, useSubjects } from "./history";
import { type Links, type Meeting, MEETING_TYPES, type MeetingType } from "./model";
import { userName, useStore } from "./store";
import { toast } from "./toast";
import { Muted, Panel, TextLink, useLater } from "./ui";

// Meetings on leads and projects. The Outlook calendar and the Teams links are only pretended.

const LOOK: Record<MeetingType, { icon: LucideIcon; color: string }> = {
  SITE: { icon: MapPin, color: "orange" },
  TEAMS: { icon: Video, color: "indigo" },
  PHONE: { icon: Phone, color: "teal" },
};
export const MEETING_COLORS: Record<MeetingType, string> = {
  SITE: LOOK.SITE.color,
  TEAMS: LOOK.TEAMS.color,
  PHONE: LOOK.PHONE.color,
};
const DURATIONS = [15, 30, 45, 60, 90, 120];

/** What a new meeting starts with. */
interface Defaults {
  title: string;
  email?: string;
  place?: string;
}

const isOver = (m: Meeting) => dayjs(m.startsAt).add(m.minutes, "minute").isBefore(dayjs());

/** Today's meetings of the user, and earlier ones that still need a result. */
export function useTodaysMeetings() {
  const { meetings, me, pageState } = useStore();
  const time = useTime();
  if (pageState === "empty") return [];
  return meetings.filter(
    (m) =>
      m.ownerId === me.userId && !m.isDone && (isOver(m) || time.day(m.startsAt) === time.today()),
  );
}

export function MeetingPanel(props: {
  by: keyof Links;
  id: string;
  /** Links for new meetings; leave out when nothing can be added any more. */
  links?: Links;
  defaults: Defaults;
}) {
  const { by, id, links, defaults } = props;
  const { t } = useTranslation();
  const { meetings } = useStore();
  const [adding, setAdding] = useState(false);
  const rows = meetings.filter((m) => m[by] === id);
  const sorted = [...rows.filter((m) => !m.isDone), ...rows.filter((m) => m.isDone).reverse()];

  return (
    <Panel
      title={t("meeting.title")}
      count={rows.filter((m) => !m.isDone).length}
      extra={
        links && (
          <Button
            size="xs"
            variant="light"
            leftSection={<Plus size={14} />}
            onClick={() => setAdding(true)}
          >
            {t("meeting.schedule")}
          </Button>
        )
      }
    >
      {rows.length === 0 && <Muted>{t("meeting.empty")}</Muted>}
      <ul className="rows">
        {sorted.map((m) => (
          <MeetingItem key={m.id} meeting={m} />
        ))}
      </ul>
      {links && adding && (
        <MeetingModal links={links} defaults={defaults} onClose={() => setAdding(false)} />
      )}
    </Panel>
  );
}

/** Detailed rows also say which lead or project the meeting is about. */
export function MeetingItem({ meeting: m, detailed }: { meeting: Meeting; detailed?: boolean }) {
  const { t } = useTranslation();
  const time = useTime();
  const later = useLater();
  const { cancelMeeting, leads, projects, me } = useStore();
  const [dialog, setDialog] = useState<"edit" | "result">();
  const { icon: Icon, color } = LOOK[m.type];
  const needsResult = !m.isDone && isOver(m);
  const project = projects.find((x) => x.id === m.projectId);
  const lead = leads.find((l) => l.id === m.leadId);

  const confirmCancel = () =>
    modals.openConfirmModal({
      title: t("meeting.cancelTitle"),
      children: (
        <Text size="sm">
          {t(m.inCalendar ? "meeting.cancelText" : "meeting.cancelTextLocal", { title: m.title })}
        </Text>
      ),
      labels: { confirm: t("meeting.cancel"), cancel: t("meeting.keep") },
      confirmProps: { color: "red" },
      onConfirm: () => {
        cancelMeeting(m.id);
        toast.success(t("meeting.cancelled"));
      },
    });

  return (
    <Group component="li" gap="sm" wrap="nowrap" align="flex-start">
      <ThemeIcon variant="light" color={m.isDone ? "gray" : color} size={34}>
        <Icon size={17} />
      </ThemeIcon>
      <div style={{ flex: 1, minWidth: 0 }}>
        <Text size="sm" fw={600} c={m.isDone ? "dimmed" : undefined}>
          {m.title}
        </Text>
        <Text size="sm">
          {time.dateTime(m.startsAt)}, {t("meeting.minutes", { n: m.minutes })}
        </Text>
        <div className="row-sub">
          <span>{[t(`meeting.${m.type}`), m.place].filter(Boolean).join(", ")}</span>
          {m.ownerId !== me.userId && <span>{userName(m.ownerId)}</span>}
        </div>
        {m.attendees.length > 0 && (
          <Text size="xs" c="dimmed" truncate title={m.attendees.join(", ")}>
            {t("meeting.with", { who: m.attendees.join(", ") })}
          </Text>
        )}
        {detailed && (project ?? lead) && (
          <Text size="sm">
            <TextLink plain to={project ? `/projects/${project.id}` : `/leads/${lead?.id}`}>
              {project?.name ?? lead?.projectName}
            </TextLink>
          </Text>
        )}
        {m.note && !detailed && (
          <Text size="sm" mt={4} className="entry-text">
            {m.note}
          </Text>
        )}
        <Group gap="xs" mt={6}>
          {m.isDone && <Badge color="teal">{t("meeting.done")}</Badge>}
          {needsResult && (
            <Button size="compact-sm" variant="light" onClick={() => setDialog("result")}>
              {t("meeting.addResult")}
            </Button>
          )}
          {!m.isDone && !needsResult && m.joinUrl && (
            <Button
              size="compact-sm"
              variant="light"
              leftSection={<Video size={14} />}
              onClick={later}
            >
              {t("meeting.join")}
            </Button>
          )}
          {!m.isDone && !m.inCalendar && <Badge color="gray">{t("meeting.notInCalendar")}</Badge>}
        </Group>
      </div>
      {!m.isDone && (
        <Menu position="bottom-end">
          <Menu.Target>
            <ActionIcon
              variant="subtle"
              color="gray"
              aria-label={`${t("common.more")}: ${m.title}`}
            >
              <EllipsisVertical size={16} />
            </ActionIcon>
          </Menu.Target>
          <Menu.Dropdown>
            <Menu.Item onClick={() => setDialog("edit")}>{t("meeting.edit")}</Menu.Item>
            <Menu.Item onClick={() => setDialog("result")}>{t("meeting.addResult")}</Menu.Item>
            <Menu.Item color="red" onClick={confirmCancel}>
              {t("meeting.cancel")}
            </Menu.Item>
          </Menu.Dropdown>
        </Menu>
      )}
      {dialog === "edit" && <MeetingModal meeting={m} onClose={() => setDialog(undefined)} />}
      {dialog === "result" && <ResultModal meeting={m} onClose={() => setDialog(undefined)} />}
    </Group>
  );
}

/** Schedules a meeting, or changes the given one. Without links the user chooses what it is about. */
export function MeetingModal(props: {
  meeting?: Meeting;
  links?: Links;
  defaults?: Defaults;
  /** Wall clock of the tenant, for a time chosen in the calendar. */
  startsAt?: string;
  onClose: () => void;
}) {
  const { meeting, defaults, onClose } = props;
  const { t } = useTranslation();
  const time = useTime();
  const rules = useRules();
  const { contacts, leads, projects, saveMeeting, hasCalendar } = useStore();
  const { groups, linksOf } = useSubjects();
  const [subject, setSubject] = useState<string | null>(null);
  const choosesSubject = !meeting && !props.links;
  const links: Links = props.links ?? meeting ?? linksOf(subject);
  const people = contacts.filter((c) => c.accountId === links.accountId);
  const primary = people.find((c) => c.id === links.contactId) ?? people[0];
  const email = defaults?.email ?? primary?.email;
  const form = useForm({
    initialValues: {
      type: meeting?.type ?? ("SITE" as MeetingType),
      title: meeting?.title ?? defaults?.title ?? "",
      startsAt: (meeting
        ? time.wallClock(meeting.startsAt)
        : (props.startsAt ??
          `${dayjs(time.today()).add(1, "day").format("YYYY-MM-DD")} 10:00:00`)) as string | null,
      minutes: String(meeting?.minutes ?? 60),
      place: meeting?.place ?? defaults?.place ?? "",
      attendees: meeting?.attendees ?? (email ? [email] : []),
      note: meeting?.note ?? "",
    },
    validate: { title: rules.required, startsAt: rules.required },
  });
  const { type } = form.values;

  /** Fills in what is known about the lead, project or account. */
  const chooseSubject = (value: string | null) => {
    setSubject(value);
    const { leadId, projectId, accountId } = linksOf(value);
    const lead = leads.find((l) => l.id === leadId);
    const project = projects.find((x) => x.id === projectId);
    const name = lead?.projectName ?? project?.name;
    const contact = contacts.find((c) => c.accountId === accountId);
    const email = lead?.email ?? contact?.email;
    form.setValues({
      title: name ? t("meeting.defaultTitle", { name }) : form.values.title,
      place: lead?.siteAddress ?? project?.siteAddress ?? "",
      attendees: email ? [email] : [],
    });
  };

  return (
    <FormModal
      title={t(meeting ? "meeting.edit" : "meeting.schedule")}
      okText={meeting || !hasCalendar ? undefined : t("meeting.send")}
      onClose={onClose}
      onSubmit={form.onSubmit((v) => {
        saveMeeting(meeting?.id, links, {
          type: v.type,
          title: v.title,
          startsAt: time.fromPicker(v.startsAt ?? ""),
          minutes: Number(v.minutes),
          place: v.type === "SITE" ? opt(v.place) : undefined,
          attendees: v.attendees,
          note: opt(v.note),
        });
        toast.success(t(hasCalendar ? "meeting.savedAndSent" : "meeting.saved"));
        onClose();
      })}
    >
      {choosesSubject && <SubjectField groups={groups} value={subject} onChange={chooseSubject} />}
      <SegmentedControl
        fullWidth
        aria-label={t("meeting.type")}
        data={MEETING_TYPES.map((value) => ({ value, label: t(`meeting.${value}`) }))}
        {...form.getInputProps("type")}
      />
      <TextInput
        label={t("meeting.subject")}
        required
        data-autofocus
        {...form.getInputProps("title")}
      />
      <div className="two-columns">
        <DateTimeField label={t("meeting.start")} required {...form.getInputProps("startsAt")} />
        <Select
          label={t("meeting.duration")}
          allowDeselect={false}
          data={DURATIONS.map((n) => ({ value: String(n), label: t("meeting.minutes", { n }) }))}
          {...form.getInputProps("minutes")}
        />
      </div>
      {type === "SITE" && <TextInput label={t("meeting.place")} {...form.getInputProps("place")} />}
      <TagsInput
        label={t("meeting.attendees")}
        placeholder={t("meeting.addEmail")}
        data={people.flatMap((c) => c.email ?? [])}
        {...form.getInputProps("attendees")}
      />
      <Textarea label={t("meeting.note")} rows={3} {...form.getInputProps("note")} />
      <Alert color={hasCalendar ? undefined : "yellow"} icon={<Info />}>
        {hasCalendar ? (
          t(type === "TEAMS" ? "meeting.teamsHint" : "meeting.calendarHint")
        ) : (
          <>
            {t("meeting.noCalendar")} <TextLink to="/settings">{t("meeting.connect")}</TextLink>
          </>
        )}
      </Alert>
    </FormModal>
  );
}

/** The result becomes activity of the lead or project. */
function ResultModal({ meeting, onClose }: { meeting: Meeting; onClose: () => void }) {
  const { t } = useTranslation();
  const rules = useRules();
  const { finishMeeting } = useStore();
  const form = useForm({ initialValues: { result: "" }, validate: { result: rules.required } });
  return (
    <FormModal
      title={t("meeting.addResult")}
      onClose={onClose}
      onSubmit={form.onSubmit(({ result }) => {
        finishMeeting(meeting.id, result);
        toast.success(t("meeting.resultSaved"));
        onClose();
      })}
    >
      <Text size="sm" fw={600}>
        {meeting.title}
      </Text>
      <Textarea
        label={t("activity.content")}
        required
        data-autofocus
        rows={4}
        {...form.getInputProps("result")}
      />
    </FormModal>
  );
}
