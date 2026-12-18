import {
  ActionIcon,
  Anchor,
  Button,
  Checkbox,
  Drawer,
  Group,
  SegmentedControl,
  Select,
  type SelectProps,
  Text,
  Textarea,
  TextInput,
  Timeline,
  Tooltip,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import {
  Car,
  FileText,
  type LucideIcon,
  Mail,
  MessageSquare,
  MessageSquarePlus,
  Pencil,
  Phone,
  Plus,
} from "lucide-react";
import dayjs from "dayjs";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { DateTimeField, FormModal, useRules } from "./forms";
import { useTime } from "./format";
import {
  type Activity,
  ACTIVITY_TYPES,
  type ActivityType,
  isClosedStage,
  PROJECT_DONE,
  type Links,
  type Task,
} from "./model";
import { userName, useStore } from "./store";
import { toast } from "./toast";
import { AccountLink, Muted, Panel, TextLink } from "./ui";

// Activity and tasks, shown the same way on leads, accounts and projects.

const ICONS: Record<ActivityType, LucideIcon> = {
  CALL: Phone,
  VISIT: Car,
  EMAIL: Mail,
  NOTE: FileText,
  SMS: MessageSquare,
};

interface Props {
  /** The record being viewed. */
  by: keyof Links;
  id: string;
  /** Links for new rows; leave out when nothing can be added any more. */
  links?: Links;
}

function ActivityTimeline({ rows }: { rows: Activity[] }) {
  const { t } = useTranslation();
  const time = useTime();
  return (
    <Timeline bulletSize={28} lineWidth={2}>
      {rows.map((a) => {
        const Icon = ICONS[a.type];
        return (
          <Timeline.Item
            key={a.id}
            bullet={<Icon size={14} />}
            title={
              <Group gap="xs" align="baseline">
                <Text size="sm" fw={600}>
                  {t(`activity.${a.type}`)}
                </Text>
                <Text size="xs" c="dimmed">
                  {time.dateTime(a.occurredAt)}, {userName(a.ownerId)}
                </Text>
              </Group>
            }
          >
            <Text size="sm" className="entry-text">
              {a.content}
            </Text>
          </Timeline.Item>
        );
      })}
    </Timeline>
  );
}

/** Everything that happened so far: emails, SMS, calls, visits and notes. */
export function ActivityDrawer({ by, id, links, onClose }: Props & { onClose: () => void }) {
  const { t } = useTranslation();
  const { activities } = useStore();
  const [type, setType] = useState("ALL");
  const [adding, setAdding] = useState(false);
  const all = activities.filter((a) => a[by] === id);
  const rows = all.filter((a) => type === "ALL" || a.type === type);
  return (
    <Drawer
      opened
      onClose={onClose}
      position="right"
      size={600}
      title={t("activity.all", { n: all.length })}
      closeOnEscape={!adding}
    >
      <div className="stack">
        <SegmentedControl
          fullWidth
          size="xs"
          aria-label={t("activity.type")}
          value={type}
          onChange={setType}
          data={[
            { value: "ALL", label: t("activity.any") },
            ...ACTIVITY_TYPES.map((value) => ({
              value,
              label: `${t(`activity.${value}`)} ${String(all.filter((a) => a.type === value).length)}`,
            })),
          ]}
        />
        {links && (
          <Button
            variant="light"
            leftSection={<Plus size={14} />}
            style={{ justifySelf: "start" }}
            onClick={() => setAdding(true)}
          >
            {t("activity.log")}
          </Button>
        )}
        {rows.length === 0 ? (
          <Muted>{t("activity.empty")}</Muted>
        ) : (
          <ActivityTimeline rows={rows} />
        )}
      </div>
      {links && adding && <ActivityModal links={links} onClose={() => setAdding(false)} />}
    </Drawer>
  );
}

/** What an activity or task can be about: open work first, then the accounts. */
export function useSubjects() {
  const { t } = useTranslation();
  const { leads, projects, accounts, accountName } = useStore();
  const groups = [
    {
      group: t("nav.leads"),
      items: leads
        .filter((l) => !isClosedStage(l.stage))
        .map((l) => ({
          value: `lead-${l.id}`,
          label: `${l.projectName}, ${l.name}`,
          links: { leadId: l.id, accountId: l.accountId, contactId: l.contactId } as Links,
        })),
    },
    {
      group: t("nav.projects"),
      items: projects
        .filter((x) => x.status !== PROJECT_DONE)
        .map((x) => ({
          value: `project-${x.id}`,
          label: x.name,
          links: { projectId: x.id, accountId: x.accountId } as Links,
        })),
    },
    {
      group: t("customers.title"),
      items: accounts.map((a) => ({
        value: `account-${a.id}`,
        label: accountName(a.id),
        links: { accountId: a.id } as Links,
      })),
    },
  ];
  const linksOf = (value?: string | null) =>
    groups.flatMap((g) => g.items).find((o) => o.value === value)?.links ?? {};
  return { groups, linksOf };
}

export function SubjectField(
  props: { groups: ReturnType<typeof useSubjects>["groups"] } & Omit<SelectProps, "data">,
) {
  const { t } = useTranslation();
  const { groups, ...rest } = props;
  return (
    <Select
      searchable
      clearable={!props.required}
      label={t("activity.about")}
      placeholder={t("activity.chooseAbout")}
      nothingFoundMessage={t("nav.noResults")}
      data={groups.map(({ group, items }) => ({
        group,
        items: items.map(({ value, label }) => ({ value, label })),
      }))}
      {...rest}
    />
  );
}

export function ActivityModal({ links, onClose }: { links: Links; onClose: () => void }) {
  const { t } = useTranslation();
  const { addActivity } = useStore();
  const time = useTime();
  const rules = useRules();
  const form = useForm({
    initialValues: {
      type: "CALL" as ActivityType,
      content: "",
      when: time.pickerNow() as string | null,
    },
    validate: {
      content: rules.required,
      when: rules.required,
    },
  });

  return (
    <FormModal
      title={t("activity.log")}
      onClose={onClose}
      onSubmit={form.onSubmit(({ when, type, content }) => {
        addActivity(links, {
          type,
          content,
          occurredAt: time.fromPicker(when ?? ""),
        });
        toast.success(t("activity.saved"));
        onClose();
      })}
    >
      <SegmentedControl
        fullWidth
        aria-label={t("activity.type")}
        data={ACTIVITY_TYPES.map((value) => ({ value, label: t(`activity.${value}`) }))}
        {...form.getInputProps("type")}
      />
      <Textarea
        label={t("activity.content")}
        required
        autosize
        minRows={4}
        data-autofocus
        {...form.getInputProps("content")}
      />
      <DateTimeField label={t("activity.when")} required {...form.getInputProps("when")} />
    </FormModal>
  );
}

export function TaskPanel({ by, id, links }: Props) {
  const { t } = useTranslation();
  const { tasks } = useStore();
  const [open, setOpen] = useState(false);
  const [showDone, setShowDone] = useState(false);

  const all = tasks.filter((k) => k[by] === id);
  const done = all.filter((k) => k.status === "DONE");
  const todo = all.filter((k) => k.status === "OPEN");

  return (
    <Panel
      title={t("task.title")}
      count={todo.length}
      extra={
        links && (
          <Button
            size="xs"
            variant="light"
            leftSection={<Plus size={14} />}
            onClick={() => setOpen(true)}
          >
            {t("task.add")}
          </Button>
        )
      }
    >
      {todo.length === 0 && <Muted>{t("task.empty")}</Muted>}
      <ul className="task-list">
        {[...todo, ...(showDone ? done : [])].map((k) => (
          <TaskItem key={k.id} task={k} />
        ))}
      </ul>
      {done.length > 0 && (
        <Anchor
          component="button"
          type="button"
          size="sm"
          mt="sm"
          ta="left"
          onClick={() => setShowDone(!showDone)}
        >
          {showDone ? t("task.hideDone") : t("task.showDone", { n: done.length })}
        </Anchor>
      )}
      {links && open && <TaskModal links={links} onClose={() => setOpen(false)} />}
    </Panel>
  );
}

export const TASK_GROUPS = ["overdue", "today", "week", "later", "none"] as const;
type TaskGroup = (typeof TASK_GROUPS)[number];

/** The user's own tasks, sorted by when they are due in the time zone of the tenant. */
export function useMyTasks() {
  const { tasks, me, pageState } = useStore();
  const time = useTime();
  const mine = pageState === "empty" ? [] : tasks.filter((k) => k.ownerId === me.userId);
  const now = new Date().toISOString();
  const today = time.today();
  const weekEnd = dayjs(today).add(7, "day").format("YYYY-MM-DD");
  const groupOf = ({ dueAt }: Task): TaskGroup => {
    if (!dueAt) return "none";
    if (dueAt < now) return "overdue";
    const day = time.day(dueAt);
    return day === today ? "today" : day <= weekEnd ? "week" : "later";
  };
  const groups: Record<TaskGroup, Task[]> = {
    overdue: [],
    today: [],
    week: [],
    later: [],
    none: [],
  };
  for (const k of mine) if (k.status === "OPEN") groups[groupOf(k)].push(k);
  return { groups, done: mine.filter((k) => k.status === "DONE") };
}

/** What the task is about. A link only when the user may open it. */
function TaskSubject({ task }: { task: Task }) {
  const { leads, projects, contacts } = useStore();
  const project = projects.find((x) => x.id === task.projectId);
  if (project)
    return (
      <TextLink plain to={`/projects/${project.id}`}>
        {project.name}
      </TextLink>
    );
  const lead = leads.find((l) => l.id === task.leadId);
  if (lead)
    return (
      <TextLink plain to={`/leads/${lead.id}`}>
        {lead.projectName}
      </TextLink>
    );
  if (task.accountId) return <AccountLink id={task.accountId} />;
  const contact = contacts.find((c) => c.id === task.contactId);
  return contact ? (
    <TextLink plain to={`/contacts/${contact.id}`}>
      {contact.name}
    </TextLink>
  ) : null;
}

/** Detailed rows stand on their own; the others are shown on the record they belong to. */
export function TaskItem({ task: k, detailed }: { task: Task; detailed?: boolean }) {
  const { t } = useTranslation();
  const time = useTime();
  const { setTaskDone, me } = useStore();
  const [dialog, setDialog] = useState<"activity" | "edit">();
  const isDone = k.status === "DONE";
  const overdue = !isDone && k.dueAt !== undefined && k.dueAt < new Date().toISOString();
  const { leadId, accountId, contactId, projectId } = k;
  const isLinked = Boolean(leadId ?? accountId ?? projectId ?? contactId);

  const toggle = (done: boolean) => {
    setTaskDone(k.id, done);
    if (!done) return;
    // The task disappears from the list at once, so a wrong tap must be easy to undo.
    toast.success(
      <Group justify="space-between">
        {t("task.done")}
        <Button
          variant="subtle"
          size="compact-sm"
          onClick={() => {
            setTaskDone(k.id, false);
            toast.hide(k.id);
          }}
        >
          {t("task.undo")}
        </Button>
      </Group>,
      k.id,
    );
  };

  return (
    <li>
      <div>
        <Checkbox
          checked={isDone}
          onChange={(e) => toggle(e.currentTarget.checked)}
          label={
            <Text inherit span c={isDone ? "dimmed" : undefined} td={isDone ? "line-through" : ""}>
              {k.title}
            </Text>
          }
        />
        <div className="task-sub">
          {k.dueAt && (
            <span className={overdue ? "overdue" : undefined}>
              {t(overdue ? "task.overdue" : "task.dueOn", { date: time.dateTime(k.dueAt) })}
            </span>
          )}
          {k.ownerId !== me.userId && <span>{userName(k.ownerId)}</span>}
          {detailed && <TaskSubject task={k} />}
        </div>
      </div>
      {detailed && (
        <Group gap={4} wrap="nowrap">
          {!isDone && (
            <Tooltip label={t("common.edit")}>
              <ActionIcon
                variant="subtle"
                color="gray"
                aria-label={`${t("common.edit")}: ${k.title}`}
                onClick={() => setDialog("edit")}
              >
                <Pencil size={16} />
              </ActionIcon>
            </Tooltip>
          )}
          {isLinked && (
            <Tooltip label={t("activity.log")}>
              <ActionIcon
                variant="subtle"
                color="gray"
                aria-label={`${t("activity.log")}: ${k.title}`}
                onClick={() => setDialog("activity")}
              >
                <MessageSquarePlus size={16} />
              </ActionIcon>
            </Tooltip>
          )}
        </Group>
      )}
      {dialog === "edit" && <TaskModal task={k} onClose={() => setDialog(undefined)} />}
      {dialog === "activity" && (
        <ActivityModal
          links={{ leadId, accountId, contactId, projectId }}
          onClose={() => setDialog(undefined)}
        />
      )}
    </li>
  );
}

/** Adds a task, or changes the given one. Without links the user may choose what it is about. */
export function TaskModal(props: { links?: Links; task?: Task; onClose: () => void }) {
  const { links, task, onClose } = props;
  // A task that is already about something keeps it.
  const canChoose =
    !links &&
    !(task?.leadId ?? task?.accountId ?? task?.projectId ?? task?.contactId);
  const { t } = useTranslation();
  const { addTask, saveTask } = useStore();
  const { groups, linksOf } = useSubjects();
  const time = useTime();
  const rules = useRules();
  const form = useForm({
    initialValues: {
      subject: null as string | null,
      title: task?.title ?? "",
      due: (task
        ? task.dueAt
          ? time.wallClock(task.dueAt)
          : null
        : `${dayjs(time.today()).add(1, "day").format("YYYY-MM-DD")} 09:00:00`) as string | null,
    },
    validate: { title: rules.required },
  });

  return (
    <FormModal
      title={t(task ? "task.edit" : "task.add")}
      onClose={onClose}
      onSubmit={form.onSubmit(({ title, due, subject }) => {
        const values = { title, dueAt: due ? time.fromPicker(due) : undefined };
        if (task) saveTask(task.id, { ...values, ...linksOf(subject) });
        else addTask(links ?? linksOf(subject), values);
        toast.success(t(task ? "task.changed" : "task.saved"));
        onClose();
      })}
    >
      <TextInput
        label={t("task.what")}
        required
        data-autofocus
        maxLength={300}
        {...form.getInputProps("title")}
      />
      {canChoose && <SubjectField groups={groups} {...form.getInputProps("subject")} />}
      <DateTimeField label={t("task.due")} clearable {...form.getInputProps("due")} />
    </FormModal>
  );
}
