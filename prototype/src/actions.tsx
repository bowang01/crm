import {
  Alert,
  Badge,
  Button,
  Card,
  Checkbox,
  FileButton,
  Group,
  Menu,
  NumberInput,
  Select,
  Text,
  Textarea,
  TextInput,
  UnstyledButton,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import {
  ArrowLeftRight,
  CalendarPlus,
  Download,
  History,
  FileSignature,
  Info,
  type LucideIcon,
  Mail,
  MessageSquare,
  Paperclip,
  Phone,
  ReceiptText,
  RefreshCw,
  StickyNote,
} from "lucide-react";
import dayjs from "dayjs";
import { type ComponentPropsWithRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router";
import { useUpload } from "./files";
import { DateField, FormModal, useRules } from "./forms";
import { formatDay, formatMoney, useTime, withGst } from "./format";
import { ActivityDrawer } from "./history";
import { MeetingModal } from "./meetings";
import {
  type ActivityType,
  isOverdue,
  type Links,
  type MessageTemplate,
  type Invoice,
  type Owned,
} from "./model";
import { QuoteBuilder } from "./quotes";
import { userName, useStore } from "./store";
import { TemplateSelect, useFill } from "./templates";
import { toast } from "./toast";
import { Muted, Panel, TextLink } from "./ui";

// What can be done for a lead, project, account or contact, always within reach next to the page.
// Email, SMS and Xero are only pretended; everything is saved as activity.

export interface ActionTarget {
  by: keyof Links;
  id: string;
  links: Links;
  /** Name of the record. */
  title: string;
  person?: string;
  phone?: string;
  email?: string;
  amount?: number;
  place?: string;
  /** Closed records can only be downloaded. */
  closed?: boolean;
}

type Dialog =
  "email" | "sms" | "call" | "note" | "activity" | "meeting" | "quote" | "invoice" | "handover";

const ACTIONS: [Exclude<Dialog, "activity">, LucideIcon][] = [
  ["email", Mail],
  ["sms", MessageSquare],
  ["call", Phone],
  ["note", StickyNote],
  ["meeting", CalendarPlus],
  ["quote", FileSignature],
  ["invoice", ReceiptText],
  ["handover", ArrowLeftRight],
];

const PATHS = {
  leadId: "leads",
  projectId: "projects",
  accountId: "accounts",
  contactId: "contacts",
} as const;

/** A quote or invoice always belongs to a lead or project, and a contact goes with its account. */
const HIDDEN: Partial<Record<keyof Links, (Dialog | "file")[]>> = {
  accountId: ["quote", "invoice"],
  contactId: ["quote", "invoice", "handover", "file"],
};

function RailButton(props: { icon: LucideIcon; label: string } & ComponentPropsWithRef<"button">) {
  const { icon: Icon, label, ...rest } = props;
  return (
    <UnstyledButton className="rail-button" {...rest}>
      <Icon size={19} />
      {label}
    </UnstyledButton>
  );
}

export function ActionRail({ target }: { target: ActionTarget }) {
  const { t } = useTranslation();
  const time = useTime();
  const { activities } = useStore();
  const [dialog, setDialog] = useState<Dialog>();
  const close = () => setDialog(undefined);
  const upload = useUpload(target.links);
  const { links, title, email, place } = target;
  const { can } = useStore();
  const hidden = [
    ...(HIDDEN[target.by] ?? []),
    ...(can.handOver === "NONE" ? (["handover"] as const) : []),
  ];

  const downloadActivity = () => {
    const cell = (value: string) => `"${value.replaceAll('"', '""')}"`;
    const rows = activities
      .filter((a) => a[target.by] === target.id)
      .map((a) => [
        time.dateTime(a.occurredAt),
        t(`activity.${a.type}`),
        userName(a.ownerId),
        a.content,
      ]);
    const header = [
      t("activity.when"),
      t("activity.type"),
      t("common.owner"),
      t("activity.content"),
    ];
    const csv = [header, ...rows].map((row) => row.map(cell).join(",")).join("\r\n");
    const url = URL.createObjectURL(new Blob(["\ufeff", csv], { type: "text/csv" }));
    Object.assign(document.createElement("a"), { href: url, download: `${title}.csv` }).click();
    URL.revokeObjectURL(url);
  };

  return (
    <Card component="aside" className="rail" padding={6} aria-label={t("actions.title")}>
      {ACTIONS.filter(([key]) => !hidden.includes(key)).map(([key, icon]) => (
        <RailButton
          key={key}
          icon={icon}
          label={t(`actions.${key}`)}
          disabled={target.closed}
          onClick={() => setDialog(key)}
        />
      ))}
      {!hidden.includes("file") && (
        <FileButton multiple onChange={(files) => void upload(files)}>
          {(button) => (
            <RailButton
              icon={Paperclip}
              label={t("actions.file")}
              disabled={target.closed}
              {...button}
            />
          )}
        </FileButton>
      )}
      <RailButton
        icon={History}
        label={t("actions.activityCount", {
          n: activities.filter((a) => a[target.by] === target.id).length,
        })}
        onClick={() => setDialog("activity")}
      />
      <Menu position="left-start">
        <Menu.Target>
          <RailButton icon={Download} label={t("actions.download")} />
        </Menu.Target>
        <Menu.Dropdown>
          <Menu.Item onClick={() => window.print()}>{t("actions.pdf")}</Menu.Item>
          <Menu.Item onClick={downloadActivity}>{t("actions.csv")}</Menu.Item>
        </Menu.Dropdown>
      </Menu>
      {dialog === "email" && <EmailModal target={target} onClose={close} />}
      {dialog === "sms" && <TextModal kind="SMS" target={target} onClose={close} />}
      {dialog === "call" && <TextModal kind="CALL" target={target} onClose={close} />}
      {dialog === "note" && <TextModal kind="NOTE" target={target} onClose={close} />}
      {dialog === "quote" && <QuoteBuilder target={target} onClose={close} />}
      {dialog === "handover" && <HandoverModal target={target} onClose={close} />}
      {dialog === "activity" && (
        <ActivityDrawer
          by={target.by}
          id={target.id}
          links={target.closed ? undefined : links}
          onClose={close}
        />
      )}
      {dialog === "meeting" && (
        <MeetingModal
          links={links}
          defaults={{ title: t("meeting.defaultTitle", { name: title }), email, place }}
          onClose={close}
        />
      )}
      {dialog === "invoice" && <InvoiceModal target={target} onClose={close} />}
    </Card>
  );
}

interface DialogProps {
  target: ActionTarget;
  onClose: () => void;
}

export function EmailModal({
  target,
  template,
  onClose,
}: DialogProps & { template?: MessageTemplate }) {
  const { t } = useTranslation();
  const rules = useRules();
  const { addActivity } = useStore();
  const fill = useFill();
  // The name of a customer says nothing as a subject.
  const subject = target.links.leadId || target.links.projectId ? target.title : "";
  const form = useForm({
    initialValues: {
      to: target.email ?? "",
      subject: template?.subject ? fill(template.subject, target) : subject,
      body: template ? fill(template.body, target) : "",
    },
    validate: { to: rules.required, subject: rules.required, body: rules.required },
  });
  return (
    <FormModal
      title={t("actions.emailTitle")}
      okText={t("actions.send")}
      onClose={onClose}
      onSubmit={form.onSubmit(({ to, subject, body }) => {
        addActivity(target.links, {
          type: "EMAIL",
          content: `${t("actions.sentTo", { to })}\n${subject}\n\n${body}`,
          occurredAt: new Date().toISOString(),
        });
        toast.success(t("actions.emailSent"));
        onClose();
      })}
    >
      <TemplateSelect
        kind="EMAIL"
        defaultId={template?.id}
        onChoose={(x) =>
          form.setValues({
            subject: x.subject ? fill(x.subject, target) : subject,
            body: fill(x.body, target),
          })
        }
      />
      <TextInput label={t("actions.to")} required {...form.getInputProps("to")} />
      <TextInput label={t("actions.subject")} required {...form.getInputProps("subject")} />
      <Textarea
        label={t("actions.message")}
        required
        data-autofocus
        rows={8}
        {...form.getInputProps("body")}
      />
    </FormModal>
  );
}

/** An SMS, a phone call or a note: one text, and a phone number for the first two. */
function TextModal(props: DialogProps & { kind: Extract<ActivityType, "SMS" | "CALL" | "NOTE"> }) {
  const { target, kind, onClose } = props;
  const { t } = useTranslation();
  const rules = useRules();
  const { addActivity, addNote } = useStore();
  const fill = useFill();
  const colleagues = useColleagues(target);
  const form = useForm({
    initialValues: { phone: target.phone ?? "", text: "" },
    validate: {
      phone: (value) => (kind === "SMS" ? rules.required(value) : null),
      text: rules.required,
    },
  });
  const { phone, text } = form.values;
  // What was typed after the last @ narrows the suggestions.
  const typed = /@([^@\s]*)$/.exec(text)?.[1]?.toLowerCase();
  return (
    <FormModal
      title={t(`actions.${kind}_title`, { name: target.person ?? target.title })}
      okText={kind === "SMS" ? t("actions.send") : undefined}
      onClose={onClose}
      onSubmit={form.onSubmit((v) => {
        if (kind === "NOTE") {
          const mentioned = colleagues.filter((id) => v.text.includes(`@${userName(id)}`));
          const path = `/${PATHS[target.by]}/${target.id}`;
          addNote(target.links, v.text, mentioned, target.title, path);
          toast.success(
            mentioned.length > 0
              ? t("actions.notified", { names: mentioned.map(userName).join(", ") })
              : t("actions.NOTE_saved"),
          );
          onClose();
          return;
        }
        addActivity(target.links, {
          type: kind,
          content: kind === "SMS" ? `${t("actions.sentTo", { to: v.phone })}\n${v.text}` : v.text,
          occurredAt: new Date().toISOString(),
        });
        toast.success(t(`actions.${kind}_saved`));
        onClose();
      })}
    >
      {kind === "SMS" && (
        <TemplateSelect
          kind="SMS"
          onChoose={(x) => form.setFieldValue("text", fill(x.body, target))}
        />
      )}
      {kind !== "NOTE" && (
        <Group align="flex-end" wrap="nowrap">
          <TextInput
            flex={1}
            label={t("common.phone")}
            required={kind === "SMS"}
            {...form.getInputProps("phone")}
          />
          {kind === "CALL" && (
            <Button
              component="a"
              href={`tel:${phone.replaceAll(" ", "")}`}
              color="teal"
              leftSection={<Phone size={16} />}
            >
              {t("actions.callNow")}
            </Button>
          )}
        </Group>
      )}
      <Textarea
        label={t(`actions.${kind}_text`)}
        description={kind === "SMS" ? t("actions.characters", { n: text.length }) : undefined}
        inputWrapperOrder={["label", "input", "description", "error"]}
        required
        data-autofocus
        rows={4}
        {...form.getInputProps("text")}
      />
      {kind === "NOTE" && (
        <Group gap={6}>
          <Text size="sm" c="dimmed">
            {t("actions.mention")}
          </Text>
          {colleagues
            .filter((id) => !typed || userName(id).toLowerCase().includes(typed))
            .map((id) => (
              <Button
                key={id}
                size="compact-xs"
                variant="default"
                onClick={() =>
                  form.setFieldValue(
                    "text",
                    `${text.replace(/@[^@\s]*$/, "").trimEnd()} @${userName(id)} `.trimStart(),
                  )
                }
              >
                @{userName(id)}
              </Button>
            ))}
        </Group>
      )}
    </FormModal>
  );
}

const useRecord = ({ by, id }: ActionTarget) => {
  const rows: Owned[] = useStore()[PATHS[by]];
  return rows.find((r) => r.id === id);
};

/** Colleagues who may open the record: its owner, and those whose role shows it. */
function useColleagues(target: ActionTarget) {
  const { me, activeMembers, roleOf } = useStore();
  const record = useRecord(target);
  return activeMembers.filter(
    (m) =>
      m.userId !== me.userId &&
      (roleOf(m).scope === "ALL" ||
        m.userId === record?.ownerId ||
        (roleOf(m).scope === "TEAM" && m.teamId === record?.teamId)),
  ).map((m) => m.userId);
}

function HandoverModal({ target, onClose }: DialogProps) {
  const { t } = useTranslation();
  const rules = useRules();
  const navigate = useNavigate();
  const { me, can, roleOf, handOver, activeMembers } = useStore();
  const record = useRecord(target);
  const form = useForm({
    initialValues: { userId: null as string | null, note: "", withWork: false },
    validate: { userId: rules.required },
  });
  const people = activeMembers.filter(
    (m) =>
      m.userId !== record?.ownerId &&
      (can.handOver === "ALL" || m.teamId === me.teamId),
  );
  return (
    <FormModal
      title={t("handover.title")}
      okText={t("handover.ok")}
      onClose={onClose}
      onSubmit={form.onSubmit(({ userId, note, withWork }) => {
        const kind = PATHS[target.by];
        if (!userId || kind === "contacts") return;
        handOver(kind, target.id, userId, note.trim(), withWork);
        toast.success(t("handover.done", { name: userName(userId) }));
        onClose();
        // Who sees only their own records can no longer open what now belongs to a colleague.
        if (can.scope === "OWN" && userId !== me.userId)
          navigate(kind === "accounts" ? "/contacts" : `/${kind}`);
      })}
    >
      <Select
        label={t("handover.to")}
        required
        data={people.map((m) => ({
          value: m.userId,
          label: `${userName(m.userId)}, ${roleOf(m).name}`,
        }))}
        {...form.getInputProps("userId")}
      />
      <Textarea
        label={t("handover.note")}
        placeholder={t("handover.placeholder")}
        rows={4}
        {...form.getInputProps("note")}
      />
      {target.by === "accountId" && (
        <Checkbox
          label={t("handover.withWork")}
          description={t("handover.withWorkHint")}
          {...form.getInputProps("withWork", { type: "checkbox" })}
        />
      )}
      <Alert icon={<Info />}>
        {t(target.by === "accountId" ? "handover.accountHint" : "handover.hint")}
      </Alert>
    </FormModal>
  );
}

function InvoiceModal({ target, onClose }: DialogProps) {
  const { t } = useTranslation();
  const rules = useRules();
  const time = useTime();
  const { addInvoice, billing } = useStore();
  const form = useForm({
    initialValues: {
      description: target.title,
      amount: (target.amount ?? "") as number | string,
      dueDate: dayjs(time.today()).add(billing.paymentDays, "day").format("YYYY-MM-DD") as string | null,
    },
    validate: { description: rules.required, amount: rules.required, dueDate: rules.required },
  });
  const amount = Number(form.values.amount);
  return (
    <FormModal
      title={t("invoice.create")}
      okText={t("invoice.send")}
      onClose={onClose}
      onSubmit={form.onSubmit(({ description, amount, dueDate }) => {
        const number = addInvoice(target.links, {
          description,
          amount: Number(amount),
          dueDate: dueDate ?? "",
        });
        toast.success(t("invoice.sent", { number }));
        onClose();
      })}
    >
      <TextInput label={t("invoice.description")} required {...form.getInputProps("description")} />
      <div className="two-columns">
        <NumberInput
          label={t("invoice.amount")}
          description={
            amount ? t("lead.inclGstValue", { amount: formatMoney(withGst(amount)) }) : " "
          }
          inputWrapperOrder={["label", "input", "description", "error"]}
          required
          prefix="$"
          thousandSeparator=","
          min={0}
          decimalScale={2}
          hideControls
          {...form.getInputProps("amount")}
        />
        <DateField label={t("invoice.due")} required {...form.getInputProps("dueDate")} />
      </div>
      <Alert icon={<Info />}>{t("invoice.hint")}</Alert>
    </FormModal>
  );
}

const INVOICE_COLORS = { DRAFT: "gray", AWAITING: "indigo", PAID: "teal", OVERDUE: "red" } as const;

/** Shown once there is an invoice. */
export function InvoicePanel({ target }: { target: ActionTarget }) {
  const { t } = useTranslation();
  const time = useTime();
  const { invoices, templates, refreshInvoices, leads, projects } = useStore();
  const [reminding, setReminding] = useState<Invoice>();
  /** The lead or project an invoice is for. */
  const workOf = (x: Invoice) => {
    const project = projects.find((p) => p.id === x.projectId);
    if (project) return { title: project.name, to: `/projects/${project.id}` };
    const lead = leads.find((l) => l.id === x.leadId);
    return lead && { title: lead.projectName, to: `/leads/${lead.id}` };
  };
  const rows = invoices.filter((x) => x[target.by] === target.id);
  if (rows.length === 0 && target.by === "leadId") return null;
  const unpaid = rows
    .filter((x) => x.status === "AWAITING")
    .reduce((sum, x) => sum + withGst(x.amount), 0);
  return (
    <Panel
      title={t("invoice.title")}
      count={rows.length}
      extra={
        <Button
          size="compact-sm"
          variant="subtle"
          leftSection={<RefreshCw size={14} />}
          onClick={() => {
            refreshInvoices(target.by, target.id);
            toast.success(t("invoice.refreshed"));
          }}
        >
          {t("invoice.refresh")}
        </Button>
      }
    >
      {rows.length === 0 && <Muted>{t("invoice.empty")}</Muted>}
      {unpaid > 0 && (
        <Text size="sm" mb="sm">
          {t("invoice.unpaid", { amount: formatMoney(unpaid) })}
        </Text>
      )}
      <ul className="rows">
        {rows.map((x) => {
          const work =
            target.by === "accountId" ? workOf(x) : undefined;
          const status = isOverdue(x, time.today()) ? "OVERDUE" : x.status;
          return (
            <li key={x.id}>
              <div className="row-line">
                <strong>{x.number}</strong>
                <span className="number">{formatMoney(withGst(x.amount))}</span>
              </div>
              <div className="row-sub">
                <Badge color={INVOICE_COLORS[status]}>{t(`invoice.${status}`)}</Badge>
                {status !== "PAID" && (
                  <span>{t("invoice.dueOn", { date: formatDay(x.dueDate) })}</span>
                )}
              </div>
              <Text size="sm">{x.description}</Text>
              {work && (
                <Text size="sm">
                  <TextLink plain to={work.to}>
                    {work.title}
                  </TextLink>
                </Text>
              )}
              {status === "OVERDUE" && (
                <Button
                  mt={6}
                  size="compact-sm"
                  variant="light"
                  color="red"
                  onClick={() => setReminding(x)}
                >
                  {t("invoice.remind")}
                </Button>
              )}
            </li>
          );
        })}
      </ul>
      {reminding && (
        <EmailModal
          target={{
            ...target,
            amount: withGst(reminding.amount),
            title: workOf(reminding)?.title ?? target.title,
            links: reminding,
          }}
          template={templates.find((x) => x.isReminder)}
          onClose={() => setReminding(undefined)}
        />
      )}
    </Panel>
  );
}
