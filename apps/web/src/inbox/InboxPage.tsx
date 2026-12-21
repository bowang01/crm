import {
  Alert,
  Badge,
  Button,
  Card,
  Group,
  Loader,
  Menu,
  SegmentedControl,
  Stack,
  Text,
  Title,
} from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { ChevronDown, MailOpen, Reply, Trash2 } from "lucide-react";
import { useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, useNavigate, useParams } from "react-router";
import {
  useDeleteInboxMessage,
  useGetInboxMessage,
  useListInboxMessages,
  useMarkInboxMessageRead,
  useSaveInboxMessage,
} from "../api/generated/endpoints/inbox-controller/inbox-controller";
import type { InboxMessageResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDateTime } from "../shared/format";
import { SendMessageModal } from "../messaging/SendMessageModal";
import { refreshInbox } from "./inboxCache";
import { useMayUseInbox } from "./useMayUseInbox";

type Filter = "ALL" | "UNREAD" | "UNKNOWN";
const FILTERS: Filter[] = ["ALL", "UNREAD", "UNKNOWN"];

/** Mail that reached the business's inbox address: read it, save it to a record, start a lead, reply. */
export function InboxPage() {
  const { t } = useTranslation();
  const { id } = useParams();
  const mayUse = useMayUseInbox();
  const [filter, setFilter] = useState<Filter>("ALL");
  const messages = useListInboxMessages({ filter, pageSize: 50 }, { query: { enabled: mayUse } });
  const formatDateTime = useFormatDateTime();

  if (!mayUse) {
    return <Alert color="gray">{t("inbox.noAccess")}</Alert>;
  }
  const items = messages.data?.items ?? [];
  return (
    <Stack gap="md">
      <Title order={2}>{t("inbox.title")}</Title>
      <Group align="flex-start" gap="lg" wrap="nowrap">
        <Stack gap="sm" style={{ width: 380, flexShrink: 0 }}>
          <SegmentedControl
            fullWidth
            value={filter}
            onChange={(value) => {
              if (FILTERS.includes(value)) setFilter(value);
            }}
            data={FILTERS.map((value) => ({ value, label: t(`inbox.filters.${value}`) }))}
          />
          {messages.isPending ? (
            <Loader size="sm" aria-label={t("common.loading")} />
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
            <Card withBorder>
              <Text c="dimmed">{t("inbox.empty")}</Text>
            </Card>
          ) : (
            <Card withBorder padding={0}>
              {items.map((message) => (
                <Link
                  key={message.id}
                  to={`/inbox/${message.id}`}
                  style={{
                    display: "block",
                    padding: "var(--mantine-spacing-sm)",
                    textDecoration: "none",
                    color: "inherit",
                    background:
                      message.id === id ? "var(--mantine-primary-color-light)" : undefined,
                    borderBottom: "1px solid var(--mantine-color-default-border)",
                  }}
                >
                  <Group justify="space-between" wrap="nowrap" gap="xs">
                    <Text size="sm" fw={message.read ? 400 : 700} truncate>
                      {message.fromName ?? message.fromEmail}
                    </Text>
                    <Text size="xs" c="dimmed" style={{ flexShrink: 0 }}>
                      {formatDateTime(message.receivedAt)}
                    </Text>
                  </Group>
                  <Text size="sm" fw={message.read ? 400 : 600} truncate>
                    {message.subject ?? t("inbox.noSubject")}
                  </Text>
                  <Text size="xs" c="dimmed" lineClamp={1}>
                    {message.snippet}
                  </Text>
                </Link>
              ))}
            </Card>
          )}
        </Stack>
        <div style={{ flex: 1, minWidth: 0 }}>
          {id === undefined ? (
            <Card withBorder>
              <Group gap="sm">
                <MailOpen size={24} />
                <Text c="dimmed">{t("inbox.choose")}</Text>
              </Group>
            </Card>
          ) : (
            <MessageView key={id} id={id} />
          )}
        </div>
      </Group>
    </Stack>
  );
}

function MessageView({ id }: { id: string }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const formatDateTime = useFormatDateTime();
  const message = useGetInboxMessage(id);
  const [replying, setReplying] = useState(false);
  const markRead = useMarkInboxMessageRead({
    mutation: {
      onSuccess: () => {
        void refreshInbox(queryClient);
      },
    },
  });
  const failed = (error: unknown) => {
    notifications.show({ color: "red", message: t(apiErrorKey(error)) });
  };
  const save = useSaveInboxMessage({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("inbox.saved") });
        void refreshInbox(queryClient);
      },
      onError: failed,
    },
  });
  const remove = useDeleteInboxMessage({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("common.deleted") });
        void refreshInbox(queryClient);
        void navigate("/inbox", { replace: true });
      },
      onError: failed,
    },
  });
  const data = message.data;
  const unread = data !== undefined && !data.read;
  useEffect(() => {
    if (unread) markRead.mutate({ id });
    // Marking is done once per opened message
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [unread, id]);

  if (message.isPending) return <Loader size="sm" aria-label={t("common.loading")} />;
  if (message.isError) return <Alert color="red">{t(apiErrorKey(message.error))}</Alert>;
  const { sender, savedTo } = message.data;
  const targets = [
    ...(sender?.leads ?? [])
      .filter((lead) => !lead.closed)
      .map((lead) => ({
        key: lead.id,
        label: t("inbox.toLead", { name: lead.name }),
        body: { leadId: lead.id },
      })),
    ...(sender?.projects ?? [])
      .filter((project) => !project.closed)
      .map((project) => ({
        key: project.id,
        label: t("inbox.toProject", { name: project.name }),
        body: { projectId: project.id },
      })),
    ...(sender?.customer
      ? [
          {
            key: sender.customer.id,
            label: t("inbox.toCustomer", { name: sender.customer.name }),
            body: { customerId: sender.customer.id },
          },
        ]
      : []),
  ];
  const replySubject = savedTo?.leadId
    ? { leadId: savedTo.leadId }
    : savedTo?.projectId
      ? { projectId: savedTo.projectId }
      : savedTo
        ? { customerId: savedTo.customerId }
        : undefined;

  return (
    <Card withBorder component="article">
      <Group justify="space-between" mb="md" align="flex-start">
        <Title order={3} fz="lg" style={{ flex: 1 }}>
          {message.data.subject ?? t("inbox.noSubject")}
        </Title>
        <Group gap="xs">
          <Button
            variant="default"
            leftSection={<Reply size={16} />}
            disabled={replySubject === undefined}
            title={replySubject === undefined ? t("inbox.replyNeedsRecord") : undefined}
            onClick={() => {
              setReplying(true);
            }}
          >
            {t("inbox.reply")}
          </Button>
          <Button
            variant="default"
            color="red"
            leftSection={<Trash2 size={16} />}
            onClick={() => {
              modals.openConfirmModal({
                title: t("inbox.deleteTitle"),
                children: <Text size="sm">{t("common.deleteText")}</Text>,
                labels: { confirm: t("common.delete"), cancel: t("common.cancel") },
                confirmProps: { color: "red" },
                onConfirm: () => {
                  remove.mutate({ id });
                },
              });
            }}
          >
            {t("common.delete")}
          </Button>
        </Group>
      </Group>
      <Group justify="space-between" mb="sm">
        <div>
          <Text fw={600}>{message.data.fromName ?? message.data.fromEmail}</Text>
          <Text size="sm" c="dimmed">
            {message.data.fromEmail}
          </Text>
        </div>
        <Text size="sm" c="dimmed">
          {formatDateTime(message.data.receivedAt)}
        </Text>
      </Group>
      <Card bg="var(--mantine-primary-color-light)" padding="sm" radius="md" mb="md">
        <Group justify="space-between" gap="xs">
          <Text size="sm">
            {sender?.customer
              ? t("inbox.isCustomer", { name: sender.customer.name })
              : sender && sender.leads.length > 0
                ? t("inbox.isLead", { name: sender.leads[0]?.name ?? "" })
                : sender?.known
                  ? t("inbox.hidden")
                  : t("inbox.stranger")}
          </Text>
          <Group gap="xs">
            {sender?.customer && (
              <Button
                size="xs"
                variant="default"
                component={Link}
                to={`/customers/${sender.customer.id}`}
              >
                {t("inbox.openCustomer")}
              </Button>
            )}
            {sender?.leads[0] && (
              <Button
                size="xs"
                variant="default"
                component={Link}
                to={`/leads/${sender.leads[0].id}`}
              >
                {t("inbox.openLead")}
              </Button>
            )}
            {savedTo ? (
              <Badge variant="light" color="green">
                {t("inbox.alreadySaved")}
              </Badge>
            ) : (
              <>
                <Button
                  size="xs"
                  variant={sender?.known ? "default" : "filled"}
                  component={Link}
                  to={`/leads/new?mail=${id}`}
                >
                  {t("inbox.createLead")}
                </Button>
                {targets.length > 0 && (
                  <Menu position="bottom-end">
                    <Menu.Target>
                      <Button
                        size="xs"
                        variant="default"
                        rightSection={<ChevronDown size={14} />}
                        loading={save.isPending}
                      >
                        {t("inbox.saveTo")}
                      </Button>
                    </Menu.Target>
                    <Menu.Dropdown>
                      {targets.map((target) => (
                        <Menu.Item
                          key={target.key}
                          onClick={() => {
                            save.mutate({ id, data: target.body });
                          }}
                        >
                          {target.label}
                        </Menu.Item>
                      ))}
                    </Menu.Dropdown>
                  </Menu>
                )}
              </>
            )}
          </Group>
        </Group>
      </Card>
      {message.data.body === undefined ? (
        <Alert color="gray">{t("inbox.recordNotOpen")}</Alert>
      ) : (
        <Text style={{ whiteSpace: "pre-wrap", wordBreak: "break-word" }}>{message.data.body}</Text>
      )}
      {message.data.attachmentNames.length > 0 && (
        <Text size="sm" c="dimmed" mt="md">
          {t("inbox.attachmentsNotKept", { count: message.data.attachmentNames.length })}
          {": "}
          {message.data.attachmentNames.join(", ")}
        </Text>
      )}
      {replying && replySubject !== undefined && (
        <SendMessageModal
          subject={replySubject}
          channel="EMAIL"
          defaults={{
            to: message.data.fromEmail,
            subject: reply(message.data),
          }}
          onClose={() => {
            setReplying(false);
          }}
        />
      )}
    </Card>
  );
}

function reply(message: InboxMessageResponse): string {
  const subject = message.subject ?? "";
  return /^re:/i.test(subject) ? subject : `Re: ${subject}`.trim();
}
