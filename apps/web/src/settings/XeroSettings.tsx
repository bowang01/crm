import { Alert, Badge, Button, Group, Loader, Stack, Text, TextInput, Title } from "@mantine/core";
import { useForm } from "@mantine/form";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useEffect } from "react";
import { useTranslation } from "react-i18next";
import { useSearchParams } from "react-router";
import {
  getGetXeroConnectionQueryKey,
  useDisconnectXero,
  useGetXeroConnection,
  useStartXeroConnection,
  useUpdateXeroSettings,
} from "../api/generated/endpoints/xero-connection-controller/xero-connection-controller";
import type { XeroConnectionResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";

/** The Xero organisation of the business, where invoices are made (docs/adr/0009). */
export function XeroSettings() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const connection = useGetXeroConnection();
  const [search, setSearch] = useSearchParams();
  const result = search.get("xero");
  const refresh = () => queryClient.invalidateQueries({ queryKey: getGetXeroConnectionQueryKey() });
  const onError = (error: unknown) => {
    notifications.show({ color: "red", message: t(apiErrorKey(error)) });
  };
  const start = useStartXeroConnection({
    mutation: {
      onSuccess: ({ authorizationUrl }) => {
        // Xero asks for consent and sends the admin back to this page
        window.location.assign(authorizationUrl);
      },
      onError,
    },
  });
  const disconnect = useDisconnectXero({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("xero.disconnected") });
        void refresh();
      },
      onError,
    },
  });

  useEffect(() => {
    if (result !== "connected" && result !== "failed") return;
    notifications.show({
      color: result === "connected" ? "green" : "red",
      message: t(result === "connected" ? "xero.nowConnected" : "xero.connectFailed"),
    });
    void queryClient.invalidateQueries({ queryKey: getGetXeroConnectionQueryKey() });
    setSearch(
      (previous) => {
        const next = new URLSearchParams(previous);
        next.delete("xero");
        return next;
      },
      { replace: true },
    );
  }, [result, queryClient, setSearch, t]);

  if (connection.isPending) return <Loader size="sm" aria-label={t("common.loading")} />;
  if (connection.isError) return <Alert color="red">{t(apiErrorKey(connection.error))}</Alert>;
  const data = connection.data;

  return (
    <Stack gap="md">
      <Title order={3}>{t("xero.title")}</Title>
      <Text size="sm" c="dimmed">
        {t("xero.hint")}
      </Text>
      {data.local && <Alert color="blue">{t("xero.local")}</Alert>}
      {!data.available ? (
        <Alert color="yellow">{t("xero.unavailable")}</Alert>
      ) : data.connected ? (
        <>
          <Group gap="xs">
            <Text size="sm" fw={500}>
              {data.organisationName ?? t("xero.organisation")}
            </Text>
            <Badge color={data.status === "NEEDS_RECONNECT" ? "red" : "green"} variant="light">
              {t(data.status === "NEEDS_RECONNECT" ? "xero.needsReconnect" : "xero.connected")}
            </Badge>
          </Group>
          {data.status === "NEEDS_RECONNECT" && (
            <Alert color="red">{t("xero.needsReconnectText")}</Alert>
          )}
          <AccountCodeForm data={data} onSaved={() => void refresh()} />
          <Group>
            {data.status === "NEEDS_RECONNECT" && (
              <Button
                loading={start.isPending}
                onClick={() => {
                  start.mutate();
                }}
              >
                {t("xero.connectAgain")}
              </Button>
            )}
            <Button
              variant="default"
              loading={disconnect.isPending}
              onClick={() => {
                modals.openConfirmModal({
                  title: t("xero.disconnectTitle"),
                  children: <Text size="sm">{t("xero.disconnectText")}</Text>,
                  labels: { confirm: t("xero.disconnect"), cancel: t("common.cancel") },
                  confirmProps: { color: "red" },
                  onConfirm: () => {
                    disconnect.mutate();
                  },
                });
              }}
            >
              {t("xero.disconnect")}
            </Button>
          </Group>
        </>
      ) : (
        <>
          <Text size="xs" c="dimmed">
            {t("xero.privacy")}
          </Text>
          <div>
            <Button
              loading={start.isPending}
              onClick={() => {
                start.mutate();
              }}
            >
              {t("xero.connect")}
            </Button>
          </div>
        </>
      )}
    </Stack>
  );
}

function AccountCodeForm({ data, onSaved }: { data: XeroConnectionResponse; onSaved: () => void }) {
  const { t } = useTranslation();
  const form = useForm({
    initialValues: { salesAccountCode: data.salesAccountCode ?? "200" },
    validate: {
      salesAccountCode: (value) =>
        /^[A-Za-z0-9._-]{1,10}$/.test(value.trim()) ? null : t("xero.accountInvalid"),
    },
  });
  const save = useUpdateXeroSettings({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("common.saved") });
        onSaved();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  return (
    <form
      onSubmit={form.onSubmit((values) => {
        save.mutate({
          data: { salesAccountCode: values.salesAccountCode.trim(), version: data.version },
        });
      })}
    >
      <Group align="flex-end">
        <TextInput
          label={t("xero.accountCode")}
          description={t("xero.accountCodeHint")}
          maxLength={10}
          {...form.getInputProps("salesAccountCode")}
        />
        <Button type="submit" variant="default" loading={save.isPending}>
          {t("common.save")}
        </Button>
      </Group>
    </form>
  );
}
