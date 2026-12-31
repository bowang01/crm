import {
  Alert,
  Button,
  Group,
  Loader,
  Select,
  Stack,
  Text,
  Textarea,
  TextInput,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { FormPanel } from "../shared/ui/FormPanel";
import { useFormPanel } from "../shared/ui/useFormPanel";
import {
  useListMessageTemplates,
  fillMessageTemplate,
} from "../api/generated/endpoints/message-template-controller/message-template-controller";
import {
  useGetMessageContext,
  useSendEmail,
  useSendSms,
} from "../api/generated/endpoints/sent-message-controller/sent-message-controller";
import { useGetMySignature } from "../api/generated/endpoints/signature-controller/signature-controller";
import type { MessageAttachmentResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { EmailEditor } from "../shared/ui/EmailEditor";
import { useEmailEditor } from "../shared/ui/useEmailEditor";
import { isBlankHtml, textToHtml, withSignature } from "../shared/ui/emailHtml";
import { type WorkSubject, refreshWork } from "../work/workCache";
import { AttachmentsField } from "./AttachmentsField";

const EMAIL_PATTERN = /^[^\s@,;<>]+@[^\s@,;<>]+\.[^\s@,;<>]+$/;

/**
 * Writes an email or SMS to the person of a record. A template fills in the words in braces for the record;
 * the member reads and changes the text before it is sent. A quote can be attached to an email as a PDF.
 */
export function SendMessageModal(props: {
  subject: WorkSubject;
  channel: "EMAIL" | "SMS";
  quote?: { id: string; number: string; title: string; link?: string };
  /** Attaches the PDF of an issued invoice made in the CRM. total and due are texts for the message. */
  invoice?: { id: string; number: string; total: string; due: string };
  /** Overrides the address and subject that the record would give, e.g. when answering a received email. */
  defaults?: { to?: string; subject?: string };
  /** Sends the email as a reply in this inbox conversation. */
  conversationId?: string;
  /** Called after the message was queued, before the modal closes. */
  onSent?: () => void;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const context = useGetMessageContext(props.subject);
  // The signature goes into the email text when it opens; an email without one is fine too
  const signature = useGetMySignature({ query: { enabled: props.channel === "EMAIL" } });
  const loading = context.isPending || (props.channel === "EMAIL" && signature.isPending);
  const { close, panel } = useFormPanel(props.onClose);
  return (
    <FormPanel
      panel={panel}
      size="lg"
      title={t(props.channel === "EMAIL" ? "messaging.sendEmail" : "messaging.sendSms")}
    >
      {loading ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : context.isError ? (
        <Alert color="red">{t(apiErrorKey(context.error))}</Alert>
      ) : (
        <MessageForm
          {...props}
          onClose={close}
          signature={signature.data?.bodyHtml}
          initialTo={
            props.defaults?.to ??
            (props.channel === "EMAIL" ? context.data.email : context.data.phone) ??
            ""
          }
        />
      )}
    </FormPanel>
  );
}

function MessageForm(props: {
  subject: WorkSubject;
  channel: "EMAIL" | "SMS";
  quote?: { id: string; number: string; title: string; link?: string };
  /** Attaches the PDF of an issued invoice made in the CRM. total and due are texts for the message. */
  invoice?: { id: string; number: string; total: string; due: string };
  initialTo: string;
  signature: string | undefined;
  defaults?: { to?: string; subject?: string };
  /** Sends the email as a reply in this inbox conversation. */
  conversationId?: string;
  /** Called after the message was queued, before the modal closes. */
  onSent?: () => void;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const { channel, quote, invoice } = props;
  const templates = useListMessageTemplates({ channel, pageSize: 100 });
  const prefill = quote?.link
    ? t("messaging.quoteLinkLine", { link: quote.link })
    : invoice
      ? t("messaging.invoiceBody", invoice)
      : "";
  const [files, setFiles] = useState<MessageAttachmentResponse[]>([]);
  const [htmlError, setHtmlError] = useState<string>();
  const editor = useEmailEditor({
    content: withSignature(textToHtml(prefill), props.signature),
    label: t("messaging.body"),
    onChange: () => {
      setHtmlError(undefined);
    },
  });
  const form = useForm({
    initialValues: {
      to: props.initialTo,
      subject: quote
        ? t("messaging.quoteSubject", { number: quote.number, title: quote.title })
        : invoice
          ? t("messaging.invoiceSubject", { number: invoice.number })
          : (props.defaults?.subject ?? ""),
      body: channel === "SMS" ? prefill : "",
    },
    validate: {
      to: (value) =>
        value.trim() === ""
          ? t(channel === "EMAIL" ? "messaging.emailRequired" : "messaging.phoneRequired")
          : channel === "EMAIL" && !EMAIL_PATTERN.test(value.trim())
            ? t("messaging.emailInvalid")
            : null,
      subject: (value) =>
        channel === "EMAIL" && value.trim() === "" ? t("messaging.subjectRequired") : null,
      body: (value) =>
        channel === "SMS" && value.trim() === "" ? t("messaging.bodyRequired") : null,
    },
  });
  const done = {
    onSuccess: () => {
      notifications.show({ color: "green", message: t("messaging.queued") });
      void refreshWork(queryClient);
      props.onSent?.();
      props.onClose();
    },
    onError: (error: unknown) => {
      notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    },
  };
  const sendEmail = useSendEmail({ mutation: done });
  const sendSms = useSendSms({ mutation: done });

  const chooseTemplate = (id: string | null) => {
    if (id === null) return;
    void fillMessageTemplate(id, props.subject)
      .then((filled) => {
        if (filled.subject !== undefined) form.setFieldValue("subject", filled.subject);
        if (channel === "EMAIL") {
          editor?.commands.setContent(
            withSignature(filled.bodyHtml ?? textToHtml(filled.body), props.signature),
          );
        } else {
          form.setFieldValue("body", filled.body);
        }
      })
      .catch((error: unknown) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      });
  };

  return (
    <form
      noValidate
      onSubmit={form.onSubmit((values) => {
        const to = values.to.trim();
        if (channel === "EMAIL") {
          const bodyHtml = editor?.getHTML() ?? "";
          if (isBlankHtml(bodyHtml)) {
            setHtmlError(t("messaging.bodyRequired"));
            return;
          }
          sendEmail.mutate({
            data: {
              ...props.subject,
              to,
              subject: values.subject.trim(),
              bodyHtml,
              ...(files.length > 0 ? { attachmentIds: files.map((file) => file.id) } : {}),
              ...(quote ? { quoteId: quote.id } : {}),
              ...(invoice ? { invoiceId: invoice.id } : {}),
              ...(props.conversationId ? { conversationId: props.conversationId } : {}),
            },
          });
        } else {
          sendSms.mutate({ data: { ...props.subject, to, body: values.body.trim() } });
        }
      })}
    >
      <Stack gap="sm">
        {props.initialTo === "" && <Alert color="gray">{t("messaging.noContact")}</Alert>}
        <Select
          label={t("messaging.template")}
          placeholder={t("messaging.templateChoose")}
          clearable
          data={(templates.data?.items ?? []).map((template) => ({
            value: template.id,
            label: template.name,
          }))}
          onChange={chooseTemplate}
        />
        <TextInput
          label={t("messaging.to")}
          required
          maxLength={channel === "EMAIL" ? 254 : 30}
          {...form.getInputProps("to")}
        />
        {channel === "EMAIL" && (
          <TextInput
            label={t("messaging.subject")}
            required
            maxLength={300}
            {...form.getInputProps("subject")}
          />
        )}
        {channel === "EMAIL" ? (
          <>
            <EmailEditor
              editor={editor}
              label={t("messaging.body")}
              required
              minHeight={200}
              error={htmlError}
            />
            <AttachmentsField files={files} onChange={setFiles} />
          </>
        ) : (
          <Textarea
            label={t("messaging.body")}
            required
            autosize
            minRows={4}
            maxLength={1000}
            data-autofocus
            description={t("messaging.smsHint")}
            {...form.getInputProps("body")}
          />
        )}
        {channel === "SMS" && (
          <Text size="xs" c="dimmed">
            {t("messaging.smsLength", { count: form.values.body.length })}
          </Text>
        )}
        {quote && (
          <Text size="sm" c="dimmed">
            {t("messaging.quoteAttached", { number: quote.number })}
          </Text>
        )}
        {invoice && (
          <Text size="sm" c="dimmed">
            {t("messaging.invoiceAttached", { number: invoice.number })}
          </Text>
        )}
        <Group justify="flex-end">
          <Button variant="default" onClick={props.onClose}>
            {t("common.cancel")}
          </Button>
          <Button type="submit" loading={sendEmail.isPending || sendSms.isPending}>
            {t("messaging.send")}
          </Button>
        </Group>
      </Stack>
    </form>
  );
}
