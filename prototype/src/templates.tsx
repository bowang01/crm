import {
  ActionIcon,
  Badge,
  Button,
  Group,
  SegmentedControl,
  Select,
  Switch,
  Tabs,
  Text,
  Textarea,
  TextInput,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { Pencil, Plus, Trash2 } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { FormModal, opt, useRules } from "./forms";
import { formatMoney } from "./format";
import { CHANNELS, type MessageTemplate, type TemplateKind } from "./model";
import { userName, useStore } from "./store";
import { toast } from "./toast";
import { Panel } from "./ui";

// Ready-made emails and SMS. Words in braces are filled in when a template is chosen.

const PLACEHOLDERS = ["{name}", "{project}", "{amount}", "{me}", "{business}"];

export function useFill() {
  const { me, tenant } = useStore();
  return (text: string, about: { title: string; person?: string; amount?: number }) =>
    text
      .replaceAll("{name}", about.person?.split(" ")[0] ?? "")
      .replaceAll("{project}", about.title)
      .replaceAll("{amount}", about.amount === undefined ? "" : formatMoney(about.amount))
      .replaceAll("{me}", userName(me.userId))
      .replaceAll("{business}", tenant.name);
}

export function TemplateSelect(props: {
  kind: TemplateKind;
  defaultId?: string;
  onChoose: (template: MessageTemplate) => void;
}) {
  const { t } = useTranslation();
  const { templates } = useStore();
  const rows = templates.filter((x) => x.kind === props.kind);
  return (
    <Select
      label={t("template.one")}
      placeholder={t("template.choose")}
      defaultValue={props.defaultId}
      data={rows.map((x) => ({ value: x.id, label: x.name }))}
      onChange={(id) => {
        const template = rows.find((x) => x.id === id);
        if (template) props.onChoose(template);
      }}
    />
  );
}

export function TemplateSettings() {
  const { t } = useTranslation();
  const { templates, deleteTemplate, autoReview, setAutoReview } = useStore();
  const [editing, setEditing] = useState<MessageTemplate | "new">();
  const [kind, setKind] = useState<TemplateKind>("EMAIL");
  return (
    <div className="stack">
      <Panel
        title={t("template.title")}
        extra={
          <Button
            size="xs"
            variant="light"
            leftSection={<Plus size={14} />}
            onClick={() => setEditing("new")}
          >
            {t("template.add")}
          </Button>
        }
      >
        <p className="hint">{t("template.hint")}</p>
        <Tabs value={kind} onChange={(value) => value && setKind(value as TemplateKind)}>
          <Tabs.List mb="md">
            {CHANNELS.map((value) => (
              <Tabs.Tab
                key={value}
                value={value}
                rightSection={
                  <Badge size="sm" circle color="gray">
                    {templates.filter((x) => x.kind === value).length}
                  </Badge>
                }
              >
                {t(`template.${value}`)}
              </Tabs.Tab>
            ))}
          </Tabs.List>
        </Tabs>
        <ul className="rows">
          {templates.filter((x) => x.kind === kind).map((x) => (
            <Group component="li" key={x.id} wrap="nowrap" align="flex-start">
              <div style={{ flex: 1, minWidth: 0 }}>
                <strong>{x.name}</strong>
                {x.subject && (
                  <Text size="sm" fw={500}>
                    {x.subject}
                  </Text>
                )}
                <Text size="sm" c="dimmed" lineClamp={2}>
                  {x.body}
                </Text>
              </div>
              <ActionIcon
                variant="subtle"
                color="gray"
                aria-label={`${t("common.edit")}: ${x.name}`}
                onClick={() => setEditing(x)}
              >
                <Pencil size={16} />
              </ActionIcon>
              <ActionIcon
                variant="subtle"
                color="gray"
                aria-label={`${t("common.delete")}: ${x.name}`}
                onClick={() => {
                  deleteTemplate(x.id);
                  toast.success(t("template.deleted"));
                }}
              >
                <Trash2 size={16} />
              </ActionIcon>
            </Group>
          ))}
        </ul>
      </Panel>
      <Panel title={t("review.title")}>
        <Switch
          label={t("review.auto")}
          description={t("review.autoHint")}
          checked={autoReview}
          onChange={(e) => setAutoReview(e.currentTarget.checked)}
        />
      </Panel>
      {editing && (
        <TemplateModal
          template={editing === "new" ? undefined : editing}
          kind={kind}
          onClose={() => setEditing(undefined)}
        />
      )}
    </div>
  );
}

function TemplateModal(props: {
  template?: MessageTemplate;
  kind: TemplateKind;
  onClose: () => void;
}) {
  const { template, onClose } = props;
  const { t } = useTranslation();
  const { saveTemplate } = useStore();
  const rules = useRules();
  const form = useForm({
    initialValues: {
      kind: template?.kind ?? props.kind,
      name: template?.name ?? "",
      subject: template?.subject ?? "",
      body: template?.body ?? "",
    },
    validate: { name: rules.required, body: rules.required },
  });
  return (
    <FormModal
      title={t(template ? "template.edit" : "template.add")}
      onClose={onClose}
      onSubmit={form.onSubmit(({ subject, ...values }) => {
        saveTemplate(template?.id, {
          ...values,
          subject: values.kind === "EMAIL" ? opt(subject) : undefined,
        });
        toast.success(t("template.saved"));
        onClose();
      })}
    >
      <SegmentedControl
        fullWidth
        aria-label={t("template.kind")}
        data={(["EMAIL", "SMS"] as const).map((value) => ({
          value,
          label: t(`template.${value}`),
        }))}
        {...form.getInputProps("kind")}
      />
      <TextInput label={t("common.name")} required {...form.getInputProps("name")} />
      {form.values.kind === "EMAIL" && (
        <TextInput label={t("actions.subject")} {...form.getInputProps("subject")} />
      )}
      <Textarea
        label={t("actions.message")}
        required
        autosize
        minRows={6}
        {...form.getInputProps("body")}
      />
      <Group gap={6}>
        <Text size="sm" c="dimmed">
          {t("template.insert")}
        </Text>
        {PLACEHOLDERS.map((word) => (
          <Button
            key={word}
            size="compact-xs"
            variant="default"
            onClick={() => form.setFieldValue("body", `${form.values.body}${word}`)}
          >
            {word}
          </Button>
        ))}
      </Group>
    </FormModal>
  );
}
