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
import type { CalendarConnectionResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";

type Provider = "MICROSOFT" | "GOOGLE";
const PROVIDERS: Provider[] = ["MICROSOFT", "GOOGLE"];

function availableOf(connection: CalendarConnectionResponse, provider: Provider): boolean {
  return provider === "GOOGLE" ? connection.googleAvailable : connection.microsoftAvailable;
}

function localOf(connection: CalendarConnectionResponse, provider: Provider): boolean {
  return provider === "GOOGLE" ? connection.googleLocal : connection.microsoftLocal;
}

/**
 * The signed-in member's calendar, Outlook or Google Calendar: connect one, connect again, disconnect
 * (docs/adr/0009, docs/adr/0018). Connecting the other one ends the first connection on the server.
 */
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
        // The provider asks for consent and sends the member back to this app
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
        notifications.show({ color: "green", message: t("calendarConnection.disconnected") });
        void queryClient.invalidateQueries({ queryKey: getGetCalendarConnectionQueryKey() });
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const name = (provider: Provider) => t(`calendarConnection.providers.${provider}`);
  const connect = (provider: Provider) => {
    start.mutate({ params: { provider } });
  };

  return (
    <Modal opened={opened} onClose={onClose} title={t("calendarConnection.title")} size="md">
      {connection.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : connection.isError ? (
        <Alert color="red">{t(apiErrorKey(connection.error))}</Alert>
      ) : connection.data.connected && connection.data.provider !== undefined ? (
        <Connected
          connection={connection.data}
          provider={connection.data.provider}
          name={name(connection.data.provider)}
          connecting={start.isPending}
          disconnecting={disconnect.isPending}
          onConnectAgain={() => {
            if (connection.data.provider !== undefined) connect(connection.data.provider);
          }}
          onDisconnect={() => {
            disconnect.mutate();
          }}
        />
      ) : (
        <Stack gap="md">
          <Text size="sm">{t("calendarConnection.hint")}</Text>
          <Text size="sm" c="dimmed">
            {t("calendarConnection.choose")}
          </Text>
          {PROVIDERS.map((provider) =>
            !availableOf(connection.data, provider) ? (
              <Alert key={provider} color="yellow">
                {t("calendarConnection.unavailable", { provider: name(provider) })}
              </Alert>
            ) : localOf(connection.data, provider) ? (
              <Alert key={provider} color="blue">
                {t("calendarConnection.local", { provider: name(provider) })}
              </Alert>
            ) : null,
          )}
          <Text size="xs" c="dimmed">
            {t("calendarConnection.privacy")}
          </Text>
          <Group>
            {PROVIDERS.filter((provider) => availableOf(connection.data, provider)).map(
              (provider) => (
                <Button
                  key={provider}
                  variant={provider === "MICROSOFT" ? "filled" : "default"}
                  loading={start.isPending && start.variables.params?.provider === provider}
                  onClick={() => {
                    connect(provider);
                  }}
                >
                  {t("calendarConnection.connect", { provider: name(provider) })}
                </Button>
              ),
            )}
          </Group>
        </Stack>
      )}
    </Modal>
  );
}

function Connected(props: {
  connection: CalendarConnectionResponse;
  provider: Provider;
  name: string;
  connecting: boolean;
  disconnecting: boolean;
  onConnectAgain: () => void;
  onDisconnect: () => void;
}) {
  const { t } = useTranslation();
  const { connection, name } = props;
  const lost = connection.status === "NEEDS_RECONNECT";
  return (
    <Stack gap="md">
      <Text size="sm">{t("calendarConnection.hint")}</Text>
      {localOf(connection, props.provider) && (
        <Alert color="blue">{t("calendarConnection.local", { provider: name })}</Alert>
      )}
      <Group gap="xs">
        <Text size="sm" fw={500}>
          {connection.accountEmail ?? t("calendarConnection.account", { provider: name })}
        </Text>
        <Badge variant="light">{name}</Badge>
        <Badge color={lost ? "red" : "green"} variant="light">
          {t(lost ? "calendarConnection.needsReconnect" : "calendarConnection.connected")}
        </Badge>
      </Group>
      {lost && (
        <Alert color="red">{t("calendarConnection.needsReconnectText", { provider: name })}</Alert>
      )}
      <Group>
        {lost && (
          <Button loading={props.connecting} onClick={props.onConnectAgain}>
            {t("calendarConnection.connectAgain")}
          </Button>
        )}
        <Button
          variant="default"
          loading={props.disconnecting}
          onClick={() => {
            modals.openConfirmModal({
              title: t("calendarConnection.disconnectTitle", { provider: name }),
              children: <Text size="sm">{t("calendarConnection.disconnectText")}</Text>,
              labels: { confirm: t("calendarConnection.disconnect"), cancel: t("common.cancel") },
              confirmProps: { color: "red" },
              onConfirm: props.onDisconnect,
            });
          }}
        >
          {t("calendarConnection.disconnect")}
        </Button>
      </Group>
    </Stack>
  );
}
