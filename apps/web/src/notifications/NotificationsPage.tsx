import {
  Alert,
  Badge,
  Button,
  Card,
  Group,
  Loader,
  Pagination,
  Stack,
  Switch,
  Text,
  UnstyledButton,
} from "@mantine/core";
import { notifications } from "@mantine/notifications";
import { type QueryClient, useQueryClient } from "@tanstack/react-query";
import { BellOff } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router";
import {
  getGetUnreadNotificationCountQueryKey,
  getListNotificationsQueryKey,
  useListNotifications,
  useMarkAllNotificationsRead,
  useMarkNotificationRead,
} from "../api/generated/endpoints/notification-controller/notification-controller";
import type { NotificationResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { PageHeader } from "../shared/ui/PageHeader";
import { useFormatDateTime } from "../shared/format";
import { notificationPath } from "./notificationLink";

const PAGE_SIZE = 20;

/** After a notification is read, the list and the number on the bell are read again. */
function refreshNotifications(queryClient: QueryClient): Promise<void> {
  const prefixes = [getListNotificationsQueryKey()[0], getGetUnreadNotificationCountQueryKey()[0]];
  return queryClient.invalidateQueries({
    predicate: (query) => {
      const [first] = query.queryKey;
      return typeof first === "string" && prefixes.some((prefix) => first.startsWith(prefix));
    },
  });
}

/** The member's notifications, newest first. Opening one marks it read and goes to its record. */
export function NotificationsPage() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [unreadOnly, setUnreadOnly] = useState(false);
  const [page, setPage] = useState(1);
  const list = useListNotifications({ unreadOnly, page, pageSize: PAGE_SIZE });
  const failed = {
    onError: (error: unknown) => {
      notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    },
  };
  const markAll = useMarkAllNotificationsRead({
    mutation: {
      ...failed,
      onSuccess: () => {
        void refreshNotifications(queryClient);
      },
    },
  });
  const items = list.data?.items ?? [];
  const total = list.data?.total ?? 0;

  return (
    <Stack gap="lg">
      <PageHeader
        title={t("notification.title")}
        actions={
          <Group gap="md">
            <Switch
              label={t("notification.unreadOnly")}
              checked={unreadOnly}
              onChange={(event) => {
                setUnreadOnly(event.currentTarget.checked);
                setPage(1);
              }}
            />
            <Button
              variant="default"
              loading={markAll.isPending}
              onClick={() => {
                markAll.mutate();
              }}
            >
              {t("notification.markAllRead")}
            </Button>
          </Group>
        }
      />
      {list.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : list.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(list.error))}
            <Button size="xs" variant="default" onClick={() => void list.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : items.length === 0 ? (
        <Card withBorder padding="xl">
          <Group justify="center" gap="xs">
            <BellOff size={20} />
            <Text c="dimmed">
              {unreadOnly ? t("notification.emptyUnread") : t("notification.empty")}
            </Text>
          </Group>
        </Card>
      ) : (
        <Card withBorder padding="0">
          {items.map((notification, index) => (
            <NotificationRow
              key={notification.id}
              notification={notification}
              first={index === 0}
              onRead={() => refreshNotifications(queryClient)}
            />
          ))}
        </Card>
      )}
      {total > PAGE_SIZE && (
        <Pagination
          value={page}
          onChange={setPage}
          total={Math.ceil(total / PAGE_SIZE)}
          aria-label={t("notification.title")}
        />
      )}
    </Stack>
  );
}

function NotificationRow(props: {
  notification: NotificationResponse;
  first: boolean;
  onRead: () => Promise<void>;
}) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const formatDateTime = useFormatDateTime();
  const { notification } = props;
  const markRead = useMarkNotificationRead();
  // A record the member can no longer open has no name, so there is nothing to open
  const path = notification.recordName === undefined ? undefined : notificationPath(notification);
  const text = t(`notification.types.${notification.type}`, {
    name: notification.recordName ?? t("notification.recordGone"),
  });

  const open = () => {
    const go = () => {
      if (path !== undefined) void navigate(path);
    };
    if (notification.read) {
      go();
      return;
    }
    markRead.mutate(
      { id: notification.id },
      {
        onSettled: () => {
          void props.onRead();
          go();
        },
      },
    );
  };

  return (
    <UnstyledButton
      onClick={open}
      disabled={path === undefined && notification.read}
      p="md"
      style={{
        borderTop: props.first ? undefined : "1px solid var(--mantine-color-default-border)",
      }}
    >
      <Group justify="space-between" wrap="nowrap">
        <div>
          <Text size="sm" fw={notification.read ? 400 : 600}>
            {text}
          </Text>
          <Text size="xs" c="dimmed">
            {formatDateTime(notification.createdAt)}
          </Text>
        </div>
        {!notification.read && (
          <Badge size="xs" variant="filled">
            {t("notification.unread")}
          </Badge>
        )}
      </Group>
    </UnstyledButton>
  );
}
