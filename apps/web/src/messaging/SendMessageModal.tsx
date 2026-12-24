import {
  Alert,
  Button,
  Group,
  Loader,
  Modal,
  Select,
  Stack,
  Text,
  Textarea,
  TextInput,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import {
  useListMessageTemplates,
  fillMessageTemplate,
} from "../api/generated/endpoints/message-template-controller/message-template-controller";
import {
  useGetMessageContext,
  useSendEmail,
  useSendSms,
} from "../api/generated/endpoints/sent-message-controller/sent-message-controller";
import { apiErrorKey } from "../api/http";
import { type WorkSubject, refreshWork } from "../work/workCache";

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
  return (
    <Modal
      opened
      onClose={props.onClose}
      size="lg"
      title={t(props.channel === "EMAIL" ? "messaging.sendEmail" : "messaging.sendSms")}
    >
      {context.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : context.isError ? (
        <Alert color="red">{t(apiErrorKey(context.error))}</Alert>
      ) : (
        <MessageForm
          {...props}
          initialTo={
            props.defaults?.to ??
            (props.channel === "EMAIL" ? context.data.email : context.data.phone) ??
            ""
          }
        />
      )}
    </Modal>
  );
}

function MessageForm(props: {
  subject: WorkSubject;
  channel: "EMAIL" | "SMS";
  quote?: { id: string; number: string; title: string; link?: string };
  /** Attaches the PDF of an issued invoice made in the CRM. total and due are texts for the message. */
  invoice?: { id: string; number: string; total: string; due: string };
  initialTo: string;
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
  const form = useForm({
    initialValues: {
      to: props.initialTo,
      subject: quote
        ? t("messaging.quoteSubject", { number: quote.number, title: quote.title })
        : invoice
          ? t("messaging.invoiceSubject", { number: invoice.number })
          : (props.defaults?.subject ?? ""),
      body: quote?.link
        ? t("messaging.quoteLinkLine", { link: quote.link })
        : invoice
          ? t("messaging.invoiceBody", invoice)
          : "",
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
      body: (value) => (value.trim() === "" ? t("messaging.bodyRequired") : null),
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
        form.setFieldValue("body", filled.body);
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
        const body = values.body.trim();
        if (channel === "EMAIL") {
          sendEmail.mutate({
            data: {
              ...props.subject,
              to,
              subject: values.subject.trim(),
              body,
              ...(quote ? { quoteId: quote.id } : {}),
              ...(invoice ? { invoiceId: invoice.id } : {}),
              ...(props.conversationId ? { conversationId: props.conversationId } : {}),
            },
          });
        } else {
          sendSms.mutate({ data: { ...props.subject, to, body } });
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
        <Textarea
          label={t("messaging.body")}
          required
          autosize
          minRows={channel === "EMAIL" ? 8 : 4}
          maxLength={channel === "EMAIL" ? 5000 : 1000}
          data-autofocus
          {...(channel === "SMS" ? { description: t("messaging.smsHint") } : {})}
          {...form.getInputProps("body")}
        />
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
