import { Alert, Badge, Button, Card, Group, Loader, Stack, Text, Title } from "@mantine/core";
import { Mail, MessageSquare } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useListSentMessages } from "../api/generated/endpoints/sent-message-controller/sent-message-controller";
import { apiErrorKey } from "../api/http";
import { useFormatDateTime } from "../shared/format";
import type { WorkSubject } from "../work/workCache";
import { SendMessageModal } from "./SendMessageModal";

const COLORS: Record<string, string> = {
  QUEUED: "gray",
  SENT: "blue",
  DELIVERED: "green",
  FAILED: "red",
  BOUNCED: "red",
};

/**
 * The emails and SMS sent from a customer, lead or project, with their delivery state, and the buttons to
 * send (not when readOnly: the page has them elsewhere).
 */
export function MessagesPanel({
  subject,
  readOnly = false,
}: {
  subject: WorkSubject;
  readOnly?: boolean;
}) {
  const { t } = useTranslation();
  const formatDateTime = useFormatDateTime();
  const messages = useListSentMessages({ ...subject, pageSize: 100 });
  const [writing, setWriting] = useState<"EMAIL" | "SMS">();
  const items = messages.data?.items ?? [];

  return (
    <Card withBorder padding="lg">
      <Group justify="space-between" mb="md">
        <Title order={4}>{t("messaging.title")}</Title>
        {!readOnly && (
          <Group gap="xs">
            <Button
              size="xs"
              variant="light"
              leftSection={<Mail size={14} />}
              onClick={() => {
                setWriting("EMAIL");
              }}
            >
              {t("messaging.sendEmail")}
            </Button>
            <Button
              size="xs"
              variant="light"
              leftSection={<MessageSquare size={14} />}
              onClick={() => {
                setWriting("SMS");
              }}
            >
              {t("messaging.sendSms")}
            </Button>
          </Group>
        )}
      </Group>
      {messages.isPending ? (
        <Loader size="xs" aria-label={t("common.loading")} />
      ) : messages.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(messages.error))}
            <Button size="xs" variant="default" onClick={() => void messages.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : items.length === 0 ? (
        <Text size="sm" c="dimmed">
          {t("messaging.empty")}
        </Text>
      ) : (
        <Stack gap="sm">
          {items.map((message) => (
            <div key={message.id}>
              <Group gap="xs">
                {message.channel === "EMAIL" ? <Mail size={14} /> : <MessageSquare size={14} />}
                <Text size="sm" fw={500}>
                  {message.subject ?? message.to}
                </Text>
                <Badge size="xs" variant="light" color={COLORS[message.status] ?? "gray"}>
                  {t(`messaging.status.${message.status}`)}
                </Badge>
              </Group>
              <Text size="xs" c="dimmed">
                {[
                  message.to,
                  formatDateTime(message.createdAt),
                  message.sender ? t("messaging.sentBy", { name: message.sender.name }) : undefined,
                  message.quoteId ? t("messaging.quoteSent") : undefined,
                  message.invoiceId ? t("messaging.invoiceSent") : undefined,
                ]
                  .filter((part) => part !== undefined)
                  .join(" · ")}
              </Text>
            </div>
          ))}
        </Stack>
      )}
      {writing && (
        <SendMessageModal
          subject={subject}
          channel={writing}
          onClose={() => {
            setWriting(undefined);
          }}
        />
      )}
    </Card>
  );
}
