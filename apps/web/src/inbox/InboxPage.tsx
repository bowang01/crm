import {
  Alert,
  Anchor,
  Badge,
  Box,
  Button,
  Card,
  Group,
  Loader,
  Menu,
  Paper,
  SegmentedControl,
  Stack,
  Text,
  Textarea,
  Title,
} from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import {
  ArrowLeft,
  ChevronDown,
  Link2,
  MailOpen,
  Send,
  SlidersHorizontal,
  Trash2,
} from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, useNavigate, useParams, useSearchParams } from "react-router";
import {
  useDeleteConversation,
  useGetConversation,
  useLinkConversation,
  useListConversations,
  useMarkConversationRead,
} from "../api/generated/endpoints/inbox-controller/inbox-controller";
import { useSendEmail } from "../api/generated/endpoints/sent-message-controller/sent-message-controller";
import type {
  ConversationResponse,
  ListConversationsFilter,
  ListConversationsList,
  ThreadMessage,
} from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { PageHeader } from "../shared/ui/PageHeader";
import { SendMessageModal } from "../messaging/SendMessageModal";
import { useFormatDateTime } from "../shared/format";
import { useIsMobile } from "../shared/responsive";
import { refreshWork } from "../work/workCache";
import { refreshInbox } from "./inboxCache";
import { recordPath, replyRecord, replySubject } from "./thread";
import { useMayUseInbox } from "./useMayUseInbox";

const FILTERS: ListConversationsFilter[] = ["ALL", "UNREAD", "UNKNOWN"];
const REPLY_MAX = 5000;

/**
 * Email conversations: Assigned to me holds the conversations of the member's own records; the shared mailbox
 * holds everything that reached the business's inbox address, for roles with the switch. A conversation reads as a
 * chat and is answered in place once it is linked to a record.
 */
export function InboxPage() {
  const { t } = useTranslation();
  const { id } = useParams();
  const [params, setParams] = useSearchParams();
  const mayUseShared = useMayUseInbox();
  const list: ListConversationsList =
    mayUseShared && params.get("list") === "SHARED" ? "SHARED" : "ASSIGNED";
  const [filter, setFilter] = useState<ListConversationsFilter>("ALL");
  const conversations = useListConversations({ list, filter, pageSize: 50 });
  const formatDateTime = useFormatDateTime();
  const query = list === "SHARED" ? "?list=SHARED" : "";

  const isMobile = useIsMobile();
  // A phone shows one pane at a time: the list, or the open conversation with a way back to the list
  const showList = !isMobile || id === undefined;
  const showConversation = !isMobile || id !== undefined;

  const items = conversations.data?.items ?? [];
  return (
    <Stack gap="lg">
      <PageHeader
        title={t("inbox.title")}
        {...(isMobile && id !== undefined
          ? {
              above: (
                <Anchor component={Link} to={`/inbox${query}`} size="sm" mb="xs" display="block">
                  <Group gap={4}>
                    <ArrowLeft size={14} />
                    {t("inbox.back")}
                  </Group>
                </Anchor>
              ),
            }
          : {})}
      />
      <Group align="flex-start" gap="lg" wrap="nowrap">
        {showList && (
          <Stack gap="sm" w={{ base: "100%", sm: 300, lg: 380 }} style={{ flexShrink: 0 }}>
            {mayUseShared && (
              <SegmentedControl
                fullWidth
                value={list}
                onChange={(value) => {
                  setParams(value === "SHARED" ? { list: "SHARED" } : {});
                }}
                data={[
                  { value: "ASSIGNED", label: t("inbox.lists.ASSIGNED") },
                  { value: "SHARED", label: t("inbox.lists.SHARED") },
                ]}
              />
            )}
            <SegmentedControl
              fullWidth
              size="xs"
              value={filter}
              onChange={(value) => {
                const chosen = FILTERS.find((option) => option === value);
                if (chosen) setFilter(chosen);
              }}
              data={FILTERS.map((value) => ({ value, label: t(`inbox.filters.${value}`) }))}
            />
            {conversations.isPending ? (
              <Loader size="sm" aria-label={t("common.loading")} />
            ) : conversations.isError ? (
              <Alert color="red">
                <Group justify="space-between">
                  {t(apiErrorKey(conversations.error))}
                  <Button size="xs" variant="default" onClick={() => void conversations.refetch()}>
                    {t("common.retry")}
                  </Button>
                </Group>
              </Alert>
            ) : items.length === 0 ? (
              <Card withBorder>
                <Text c="dimmed">{t(`inbox.empty.${list}`)}</Text>
              </Card>
            ) : (
              <Card withBorder padding={0}>
                {items.map((conversation) => {
                  const unread = conversation.unreadCount > 0;
                  return (
                    <Link
                      key={conversation.id}
                      to={`/inbox/${conversation.id}${query}`}
                      style={{
                        display: "block",
                        padding: "var(--mantine-spacing-sm)",
                        textDecoration: "none",
                        color: "inherit",
                        background:
                          conversation.id === id ? "var(--mantine-primary-color-light)" : undefined,
                        borderBottom: "1px solid var(--mantine-color-default-border)",
                      }}
                    >
                      <Group justify="space-between" wrap="nowrap" gap="xs">
                        <Text size="sm" fw={unread ? 700 : 400} truncate>
                          {conversation.outsideName ?? conversation.outsideEmail}
                        </Text>
                        <Group gap={6} wrap="nowrap" style={{ flexShrink: 0 }}>
                          {unread && (
                            <Badge size="xs" circle>
                              {conversation.unreadCount}
                            </Badge>
                          )}
                          <Text size="xs" c="dimmed">
                            {formatDateTime(conversation.lastMessageAt)}
                          </Text>
                        </Group>
                      </Group>
                      <Group gap={6} wrap="nowrap">
                        {conversation.linkedTo && (
                          <Link2
                            size={12}
                            aria-label={t("inbox.linked")}
                            style={{ flexShrink: 0 }}
                          />
                        )}
                        <Text size="sm" fw={unread ? 600 : 400} truncate>
                          {conversation.subject ?? t("inbox.noSubject")}
                        </Text>
                        {conversation.inPool && (
                          <Badge size="xs" variant="light" color="orange" style={{ flexShrink: 0 }}>
                            {t("inbox.inPool")}
                          </Badge>
                        )}
                      </Group>
                      {conversation.snippet !== undefined && (
                        <Text size="xs" c="dimmed" lineClamp={1}>
                          {conversation.snippet}
                        </Text>
                      )}
                    </Link>
                  );
                })}
              </Card>
            )}
          </Stack>
        )}
        {showConversation && (
          <div style={{ flex: 1, minWidth: 0 }}>
            {id === undefined ? (
              <Card withBorder>
                <Group gap="sm">
                  <MailOpen size={24} />
                  <Text c="dimmed">{t("inbox.choose")}</Text>
                </Group>
              </Card>
            ) : (
              <ConversationView key={id} id={id} back={`/inbox${query}`} />
            )}
          </div>
        )}
      </Group>
    </Stack>
  );
}

function ConversationView({ id, back }: { id: string; back: string }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const mayUseShared = useMayUseInbox();
  const conversation = useGetConversation(id);
  const failed = (error: unknown) => {
    notifications.show({ color: "red", message: t(apiErrorKey(error)) });
  };
  const markRead = useMarkConversationRead({
    mutation: {
      onSuccess: () => {
        void refreshInbox(queryClient);
      },
    },
  });
  const link = useLinkConversation({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("inbox.saved") });
        void refreshInbox(queryClient);
        void refreshWork(queryClient);
      },
      onError: failed,
    },
  });
  const remove = useDeleteConversation({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("common.deleted") });
        void refreshInbox(queryClient);
        void navigate(back, { replace: true });
      },
      onError: failed,
    },
  });
  const data = conversation.data;
  const unread = data?.messages.some((message) => !message.read) ?? false;
  useEffect(() => {
    if (unread) markRead.mutate({ id });
    // Marking is done once per opened conversation
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [unread, id]);

  if (conversation.isPending) return <Loader size="sm" aria-label={t("common.loading")} />;
  if (conversation.isError) {
    return <Alert color="red">{t(apiErrorKey(conversation.error))}</Alert>;
  }
  const { sender, linkedTo } = conversation.data;
  const targets = [
    ...sender.leads
      .filter((lead) => !lead.closed)
      .map((lead) => ({
        key: lead.id,
        label: t("inbox.toLead", { name: lead.name }),
        body: { leadId: lead.id },
      })),
    ...sender.projects
      .filter((project) => !project.closed)
      .map((project) => ({
        key: project.id,
        label: t("inbox.toProject", { name: project.name }),
        body: { projectId: project.id },
      })),
    ...(sender.customer
      ? [
          {
            key: sender.customer.id,
            label: t("inbox.toCustomer", { name: sender.customer.name }),
            body: { customerId: sender.customer.id },
          },
        ]
      : []),
  ];

  return (
    <Card withBorder component="article" padding={0}>
      <Box p="md" style={{ borderBottom: "1px solid var(--mantine-color-default-border)" }}>
        <Group justify="space-between" align="flex-start" gap="sm">
          <div style={{ flex: 1, minWidth: 0 }}>
            <Title order={3} fz="lg">
              {conversation.data.subject ?? t("inbox.noSubject")}
            </Title>
            <Text size="sm" c="dimmed">
              {conversation.data.outsideName
                ? `${conversation.data.outsideName} · ${conversation.data.outsideEmail}`
                : conversation.data.outsideEmail}
            </Text>
          </div>
          <Group gap="xs">
            {linkedTo ? (
              <Button
                size="xs"
                variant="light"
                color="green"
                leftSection={<Link2 size={14} />}
                component={Link}
                to={recordPath(linkedTo)}
              >
                {t("inbox.openRecord")}
              </Button>
            ) : conversation.data.inPool ? (
              // A pool enquiry came from it: the lead made in the pool takes it over
              <Button size="xs" variant="light" component={Link} to="/pool">
                {t("inbox.openInPool")}
              </Button>
            ) : (
              <>
                <Button
                  size="xs"
                  variant={sender.known ? "default" : "filled"}
                  component={Link}
                  to={`/leads/new?conversation=${id}`}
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
                        loading={link.isPending}
                      >
                        {t("inbox.saveTo")}
                      </Button>
                    </Menu.Target>
                    <Menu.Dropdown>
                      {targets.map((target) => (
                        <Menu.Item
                          key={target.key}
                          onClick={() => {
                            link.mutate({ id, data: target.body });
                          }}
                        >
                          {target.label}
                        </Menu.Item>
                      ))}
                    </Menu.Dropdown>
                  </Menu>
                )}
                {mayUseShared && (
                  <Button
                    size="xs"
                    variant="default"
                    color="red"
                    leftSection={<Trash2 size={14} />}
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
                )}
              </>
            )}
          </Group>
        </Group>
        {!linkedTo && (
          <Text size="sm" mt="xs">
            {conversation.data.inPool
              ? t("inbox.inPoolHint")
              : sender.customer
                ? t("inbox.isCustomer", { name: sender.customer.name })
                : sender.leads[0]
                  ? t("inbox.isLead", { name: sender.leads[0].name })
                  : sender.known
                    ? t("inbox.hidden")
                    : t("inbox.stranger")}
          </Text>
        )}
      </Box>
      {conversation.data.mayRead ? (
        <Thread conversation={conversation.data} />
      ) : (
        <Box p="md">
          <Alert color="gray">{t("inbox.recordNotOpen")}</Alert>
        </Box>
      )}
      {conversation.data.mayRead && <ReplyBox conversation={conversation.data} />}
    </Card>
  );
}

function Thread({ conversation }: { conversation: ConversationResponse }) {
  const { t } = useTranslation();
  const end = useRef<HTMLDivElement>(null);
  const count = conversation.messages.length;
  useEffect(() => {
    end.current?.scrollIntoView({ block: "end" });
  }, [count]);
  return (
    <Stack
      gap="sm"
      p="md"
      style={{ maxHeight: "60vh", overflowY: "auto", background: "var(--mantine-color-body)" }}
    >
      {conversation.messageTotal > count && (
        <Text size="xs" c="dimmed" ta="center">
          {t("inbox.olderOnRecord", { count: conversation.messageTotal - count })}
        </Text>
      )}
      {conversation.messages.map((message) => (
        <Bubble key={message.id} message={message} />
      ))}
      <div ref={end} />
    </Stack>
  );
}

function Bubble({ message }: { message: ThreadMessage }) {
  const { t } = useTranslation();
  const formatDateTime = useFormatDateTime();
  const sent = message.direction === "SENT";
  const failed = message.status === "FAILED" || message.status === "BOUNCED";
  return (
    <Group justify={sent ? "flex-end" : "flex-start"} wrap="nowrap">
      <Paper
        p="sm"
        radius="md"
        withBorder={!sent}
        maw="80%"
        bg={sent ? "var(--mantine-primary-color-light)" : undefined}
        style={failed ? { outline: "1px solid var(--mantine-color-red-6)" } : undefined}
      >
        <Group justify="space-between" gap="md" mb={4} wrap="nowrap">
          <Text size="xs" fw={600}>
            {sent ? (message.senderName ?? t("inbox.us")) : t("inbox.them")}
          </Text>
          <Text size="xs" c="dimmed">
            {formatDateTime(message.at)}
          </Text>
        </Group>
        <Text size="sm" style={{ whiteSpace: "pre-wrap", wordBreak: "break-word" }}>
          {message.body}
        </Text>
        {message.attachmentNames.length > 0 && (
          <Text size="xs" c="dimmed" mt={4}>
            {t("inbox.attachmentsNotKept", { count: message.attachmentNames.length })}
            {": "}
            {message.attachmentNames.join(", ")}
          </Text>
        )}
        {sent && message.status !== undefined && message.status !== "DELIVERED" && (
          <Badge size="xs" mt={4} variant="light" color={failed ? "red" : "gray"}>
            {t(`messaging.status.${message.status}`)}
          </Badge>
        )}
      </Paper>
    </Group>
  );
}

function ReplyBox({ conversation }: { conversation: ConversationResponse }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [body, setBody] = useState("");
  const [moreOptions, setMoreOptions] = useState(false);
  const record = conversation.mayReply ? replyRecord(conversation.linkedTo) : undefined;
  const subject = replySubject(conversation.subject);
  const send = useSendEmail({
    mutation: {
      onSuccess: () => {
        setBody("");
        notifications.show({ color: "green", message: t("messaging.queued") });
        void refreshInbox(queryClient);
        void refreshWork(queryClient);
      },
      onError: (error: unknown) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  if (record === undefined) {
    return (
      <Box p="md" style={{ borderTop: "1px solid var(--mantine-color-default-border)" }}>
        <Text size="sm" c="dimmed">
          {t("inbox.replyNeedsRecord")}
        </Text>
      </Box>
    );
  }
  const text = body.trim();
  return (
    <Box p="md" style={{ borderTop: "1px solid var(--mantine-color-default-border)" }}>
      <form
        noValidate
        onSubmit={(event) => {
          event.preventDefault();
          if (text === "") return;
          send.mutate({
            data: {
              ...record,
              conversationId: conversation.id,
              to: conversation.outsideEmail,
              subject,
              body: text,
            },
          });
        }}
      >
        <Textarea
          aria-label={t("inbox.replyLabel")}
          placeholder={t("inbox.replyPlaceholder", {
            name: conversation.outsideName ?? conversation.outsideEmail,
          })}
          autosize
          minRows={2}
          maxRows={8}
          maxLength={REPLY_MAX}
          value={body}
          onChange={(event) => {
            setBody(event.currentTarget.value);
          }}
        />
        <Group justify="space-between" mt="xs">
          <Anchor
            component="button"
            type="button"
            size="sm"
            onClick={() => {
              setMoreOptions(true);
            }}
          >
            <Group gap={4}>
              <SlidersHorizontal size={14} />
              {t("inbox.moreOptions")}
            </Group>
          </Anchor>
          <Button
            type="submit"
            size="sm"
            leftSection={<Send size={14} />}
            disabled={text === ""}
            loading={send.isPending}
          >
            {t("inbox.send")}
          </Button>
        </Group>
      </form>
      {moreOptions && (
        <SendMessageModal
          subject={record}
          channel="EMAIL"
          conversationId={conversation.id}
          defaults={{ to: conversation.outsideEmail, subject }}
          onSent={() => {
            void refreshInbox(queryClient);
          }}
          onClose={() => {
            setMoreOptions(false);
          }}
        />
      )}
    </Box>
  );
}
