import {
  ActionIcon,
  Alert,
  Button,
  Group,
  Loader,
  Modal,
  Stack,
  Table,
  Tabs,
  Text,
  Textarea,
  TextInput,
  Title,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { Pencil, Plus, Trash2 } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  getListMessageTemplatesQueryKey,
  useCreateMessageTemplate,
  useDeleteMessageTemplate,
  useListMessageTemplates,
  useUpdateMessageTemplate,
} from "../api/generated/endpoints/message-template-controller/message-template-controller";
import type { MessageTemplateResponse } from "../api/generated/model";
import { ApiError, apiErrorKey } from "../api/http";
import { EmailEditor } from "../shared/ui/EmailEditor";
import { useEmailEditor } from "../shared/ui/useEmailEditor";
import { isBlankHtml, textToHtml } from "../shared/ui/emailHtml";

type Channel = "EMAIL" | "SMS";
const WORDS = ["name", "project", "amount", "me", "business"] as const;

/** Email and SMS templates: every member uses them, members who change the settings manage them. */
export function MessageTemplateSettings() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [channel, setChannel] = useState<Channel>("EMAIL");
  const [dialog, setDialog] = useState<{ template?: MessageTemplateResponse }>();
  const templates = useListMessageTemplates({ channel, pageSize: 100 });
  const refresh = () =>
    queryClient.invalidateQueries({ queryKey: getListMessageTemplatesQueryKey().slice(0, 1) });
  const remove = useDeleteMessageTemplate({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("common.deleted") });
        void refresh();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });

  return (
    <Stack gap="md">
      <Group justify="space-between">
        <Title order={3}>{t("messageTemplate.title")}</Title>
        <Button
          size="xs"
          leftSection={<Plus size={14} />}
          onClick={() => {
            setDialog({});
          }}
        >
          {t("messageTemplate.add")}
        </Button>
      </Group>
      <Text size="sm" c="dimmed">
        {t("messageTemplate.hint")}
      </Text>
      <Tabs
        value={channel}
        onChange={(value) => {
          if (value === "EMAIL" || value === "SMS") setChannel(value);
        }}
      >
        <Tabs.List>
          <Tabs.Tab value="EMAIL">{t("messageTemplate.EMAIL")}</Tabs.Tab>
          <Tabs.Tab value="SMS">{t("messageTemplate.SMS")}</Tabs.Tab>
        </Tabs.List>
      </Tabs>
      {templates.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : templates.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(templates.error))}
            <Button size="xs" variant="default" onClick={() => void templates.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : templates.data.items.length === 0 ? (
        <Text c="dimmed">{t("messageTemplate.empty")}</Text>
      ) : (
        <Table.ScrollContainer minWidth={400} type="native">
          <Table verticalSpacing="sm">
            <Table.Tbody>
              {templates.data.items.map((template) => (
                <Table.Tr key={template.id}>
                  <Table.Td>
                    <Text fw={600}>{template.name}</Text>
                    {template.subject && <Text size="sm">{template.subject}</Text>}
                    <Text size="sm" c="dimmed" lineClamp={2}>
                      {template.body}
                    </Text>
                  </Table.Td>
                  <Table.Td w={90}>
                    <Group gap={4} wrap="nowrap" justify="flex-end">
                      <ActionIcon
                        variant="subtle"
                        color="gray"
                        aria-label={`${t("common.edit")}: ${template.name}`}
                        onClick={() => {
                          setDialog({ template });
                        }}
                      >
                        <Pencil size={16} />
                      </ActionIcon>
                      <ActionIcon
                        variant="subtle"
                        color="gray"
                        aria-label={`${t("common.delete")}: ${template.name}`}
                        onClick={() => {
                          modals.openConfirmModal({
                            title: t("messageTemplate.deleteTitle", { name: template.name }),
                            children: <Text size="sm">{t("common.deleteText")}</Text>,
                            labels: { confirm: t("common.delete"), cancel: t("common.cancel") },
                            confirmProps: { color: "red" },
                            onConfirm: () => {
                              remove.mutate({ id: template.id });
                            },
                          });
                        }}
                      >
                        <Trash2 size={16} />
                      </ActionIcon>
                    </Group>
                  </Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      )}
      {dialog && (
        <TemplateModal
          channel={dialog.template?.channel ?? channel}
          {...(dialog.template ? { template: dialog.template } : {})}
          onClose={() => {
            setDialog(undefined);
          }}
          onSaved={() => void refresh()}
        />
      )}
    </Stack>
  );
}

function TemplateModal(props: {
  channel: Channel;
  template?: MessageTemplateResponse;
  onClose: () => void;
  onSaved: () => void;
}) {
  const { t } = useTranslation();
  const { template, channel } = props;
  const [htmlError, setHtmlError] = useState<string>();
  const editor = useEmailEditor({
    content: template?.bodyHtml ?? textToHtml(template?.body ?? ""),
    label: t("messageTemplate.body"),
    onChange: () => {
      setHtmlError(undefined);
    },
  });
  const form = useForm({
    initialValues: {
      name: template?.name ?? "",
      subject: template?.subject ?? "",
      body: template?.body ?? "",
    },
    validate: {
      name: (value) => (value.trim() === "" ? t("common.nameRequired") : null),
      subject: (value) =>
        channel === "EMAIL" && value.trim() === "" ? t("messageTemplate.subjectRequired") : null,
      body: (value) =>
        channel === "SMS" && value.trim() === "" ? t("messageTemplate.bodyRequired") : null,
    },
  });
  const done = () => {
    notifications.show({ color: "green", message: t("common.saved") });
    props.onSaved();
    props.onClose();
  };
  const failed = (error: unknown) => {
    if (error instanceof ApiError && error.code === "NAME_TAKEN") {
      form.setFieldError("name", t("settings.taken"));
    } else {
      notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    }
  };
  const create = useCreateMessageTemplate({ mutation: { onSuccess: done, onError: failed } });
  const update = useUpdateMessageTemplate({ mutation: { onSuccess: done, onError: failed } });

  return (
    <Modal
      opened
      onClose={props.onClose}
      size="lg"
      title={
        t(template ? "messageTemplate.edit" : "messageTemplate.add") +
        ` (${t(`messageTemplate.${channel}`)})`
      }
    >
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          const name = values.name.trim();
          const bodyHtml = editor?.getHTML() ?? "";
          if (channel === "EMAIL" && isBlankHtml(bodyHtml)) {
            setHtmlError(t("messageTemplate.bodyRequired"));
            return;
          }
          const text =
            channel === "EMAIL"
              ? { subject: values.subject.trim(), bodyHtml }
              : { body: values.body.trim() };
          if (template) {
            update.mutate({
              id: template.id,
              data: { name, ...text, version: template.version },
            });
          } else {
            create.mutate({ data: { channel, name, ...text } });
          }
        })}
      >
        <Stack gap="sm">
          <TextInput
            label={t("common.name")}
            required
            maxLength={100}
            data-autofocus
            {...form.getInputProps("name")}
          />
          {channel === "EMAIL" && (
            <TextInput
              label={t("messageTemplate.subject")}
              required
              maxLength={300}
              {...form.getInputProps("subject")}
            />
          )}
          {channel === "EMAIL" ? (
            <EmailEditor
              editor={editor}
              label={t("messageTemplate.body")}
              required
              minHeight={200}
              error={htmlError}
            />
          ) : (
            <Textarea
              label={t("messageTemplate.body")}
              required
              autosize
              minRows={6}
              maxLength={1000}
              {...form.getInputProps("body")}
            />
          )}
          <Group gap={6}>
            <Text size="sm" c="dimmed">
              {t("messageTemplate.insert")}
            </Text>
            {WORDS.map((word) => (
              <Button
                key={word}
                size="compact-xs"
                variant="default"
                onClick={() => {
                  if (channel === "EMAIL") {
                    editor?.chain().focus().insertContent(`{${word}}`).run();
                  } else {
                    form.setFieldValue("body", `${form.values.body}{${word}}`);
                  }
                }}
              >
                {t(`messageTemplate.words.${word}`)}
              </Button>
            ))}
          </Group>
          <Group justify="flex-end">
            <Button variant="default" onClick={props.onClose}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" loading={create.isPending || update.isPending}>
              {t("common.save")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}
