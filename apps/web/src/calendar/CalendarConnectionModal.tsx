import { Alert, Badge, Button, Group, Loader, Modal, Stack, Text } from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import {
  getGetCalendarConnectionQueryKey,
  useDisconnectCalendar,
  useGetCalendarConnection,
  useStartCalendarConnection,
} from "../api/generated/endpoints/calendar-connection-controller/calendar-connection-controller";
import { apiErrorKey } from "../api/http";

/** The signed-in member's Outlook calendar: connect, connect again, disconnect (docs/adr/0009). */
export function CalendarConnectionModal({
  opened,
  onClose,
}: {
  opened: boolean;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const connection = useGetCalendarConnection({ query: { enabled: opened } });
  const start = useStartCalendarConnection({
    mutation: {
      onSuccess: ({ authorizationUrl }) => {
        // Microsoft asks for consent and sends the member back to this app
        window.location.assign(authorizationUrl);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const disconnect = useDisconnectCalendar({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("outlook.disconnected") });
        void queryClient.invalidateQueries({ queryKey: getGetCalendarConnectionQueryKey() });
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });

  return (
    <Modal opened={opened} onClose={onClose} title={t("outlook.title")} size="md">
      {connection.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : connection.isError ? (
        <Alert color="red">{t(apiErrorKey(connection.error))}</Alert>
      ) : (
        <Stack gap="md">
          <Text size="sm">{t("outlook.hint")}</Text>
          {connection.data.local && <Alert color="blue">{t("outlook.local")}</Alert>}
          {!connection.data.available ? (
            <Alert color="yellow">{t("outlook.unavailable")}</Alert>
          ) : connection.data.connected ? (
            <>
              <Group gap="xs">
                <Text size="sm" fw={500}>
                  {connection.data.accountEmail ?? t("outlook.account")}
                </Text>
                <Badge
                  color={connection.data.status === "NEEDS_RECONNECT" ? "red" : "green"}
                  variant="light"
                >
                  {t(
                    connection.data.status === "NEEDS_RECONNECT"
                      ? "outlook.needsReconnect"
                      : "outlook.connected",
                  )}
                </Badge>
              </Group>
              {connection.data.status === "NEEDS_RECONNECT" && (
                <Alert color="red">{t("outlook.needsReconnectText")}</Alert>
              )}
              <Group>
                {connection.data.status === "NEEDS_RECONNECT" && (
                  <Button
                    loading={start.isPending}
                    onClick={() => {
                      start.mutate();
                    }}
                  >
                    {t("outlook.connectAgain")}
                  </Button>
                )}
                <Button
                  variant="default"
                  loading={disconnect.isPending}
                  onClick={() => {
                    modals.openConfirmModal({
                      title: t("outlook.disconnectTitle"),
                      children: <Text size="sm">{t("outlook.disconnectText")}</Text>,
                      labels: { confirm: t("outlook.disconnect"), cancel: t("common.cancel") },
                      confirmProps: { color: "red" },
                      onConfirm: () => {
                        disconnect.mutate();
                      },
                    });
                  }}
                >
                  {t("outlook.disconnect")}
                </Button>
              </Group>
            </>
          ) : (
            <>
              <Text size="xs" c="dimmed">
                {t("outlook.privacy")}
              </Text>
              <div>
                <Button
                  loading={start.isPending}
                  onClick={() => {
                    start.mutate();
                  }}
                >
                  {t("outlook.connect")}
                </Button>
              </div>
            </>
          )}
        </Stack>
      )}
    </Modal>
  );
}
