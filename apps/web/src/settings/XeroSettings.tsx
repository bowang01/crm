import {
  Alert,
  Badge,
  Button,
  Checkbox,
  Group,
  Loader,
  Stack,
  Switch,
  Text,
  TextInput,
  Title,
} from "@mantine/core";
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
import {
  type XeroConnectionResponse,
  XeroConnectionResponseHiddenInvoiceFieldsItem,
} from "../api/generated/model";
import { useFullSyncInvoices } from "../api/generated/endpoints/invoice-controller/invoice-controller";
import { apiErrorKey } from "../api/http";
import { refreshInvoices } from "../invoices/invoiceCache";
import { useFormatDateTime } from "../shared/format";
import { syncProblem } from "./xeroSync";

/** Where the business makes its invoices: in its Xero organisation (docs/adr/0009) or in the CRM (docs/adr/0014). */
export function XeroSettings() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const connection = useGetXeroConnection();
  const [search, setSearch] = useSearchParams();
  const result = search.get("xero");
  const refresh = () => queryClient.invalidateQueries({ queryKey: getGetXeroConnectionQueryKey() });
  const onSaved = () => {
    void refresh();
    void refreshInvoices(queryClient);
  };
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
        // New invoices are made in the CRM from now on
        onSaved();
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
      <Title order={3}>{t("invoicing.title")}</Title>
      <Text size="sm" c="dimmed">
        {t("invoicing.hint")}
      </Text>
      <Alert color="blue">
        {t(data.newInvoicesInXero ? "invoicing.nowXero" : "invoicing.nowCrm")}
      </Alert>
      <Title order={4}>{t("xero.title")}</Title>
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
          <SyncStatus
            data={data}
            onQueued={() => {
              void refresh();
            }}
          />
          <NewInvoicesSwitch data={data} onSaved={onSaved} />
          <InvoiceSettingsForm data={data} onSaved={onSaved} />
          <Text size="xs" c="dimmed">
            {t("xero.connectAgainHint")}
          </Text>
          <Group>
            <Button
              variant={data.status === "NEEDS_RECONNECT" ? "filled" : "default"}
              loading={start.isPending}
              onClick={() => {
                start.mutate();
              }}
            >
              {t("xero.connectAgain")}
            </Button>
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

/**
 * When invoices were last updated from Xero, and what is wrong once syncing keeps failing (docs/adr/0015). A full
 * resync asks Xero about every open invoice by id, for an admin who thinks something was missed.
 */
function SyncStatus({ data, onQueued }: { data: XeroConnectionResponse; onQueued: () => void }) {
  const { t } = useTranslation();
  const formatDateTime = useFormatDateTime();
  const fullSync = useFullSyncInvoices({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("xero.sync.fullQueued") });
        onQueued();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  return (
    <Stack gap="xs">
      <Text size="sm">
        {data.lastSyncSucceededAt === undefined
          ? t("xero.sync.never")
          : t("xero.sync.last", { time: formatDateTime(data.lastSyncSucceededAt) })}
      </Text>
      {data.syncFailing && data.status !== "NEEDS_RECONNECT" && (
        <Alert color="red">
          {t(`xero.sync.problem.${syncProblem(data.lastSyncErrorCode ?? "")}`)}
        </Alert>
      )}
      <div>
        <Button
          size="xs"
          variant="default"
          loading={fullSync.isPending}
          onClick={() => {
            fullSync.mutate();
          }}
        >
          {t("xero.sync.full")}
        </Button>
      </div>
    </Stack>
  );
}

/** Where new invoices are made while Xero is connected. Asks first, because the two number their invoices apart. */
function NewInvoicesSwitch({
  data,
  onSaved,
}: {
  data: XeroConnectionResponse;
  onSaved: () => void;
}) {
  const { t } = useTranslation();
  const save = useUpdateXeroSettings({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("common.saved") });
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
      onSettled: onSaved,
    },
  });
  return (
    <Switch
      label={t("invoicing.inXero")}
      description={t("invoicing.inXeroHint")}
      checked={data.newInvoicesInXero}
      disabled={save.isPending}
      onChange={({ currentTarget }) => {
        const inXero = currentTarget.checked;
        modals.openConfirmModal({
          title: t(inXero ? "invoicing.toXeroTitle" : "invoicing.toCrmTitle"),
          children: (
            <Text size="sm">{t(inXero ? "invoicing.toXeroText" : "invoicing.toCrmText")}</Text>
          ),
          labels: { confirm: t("invoicing.change"), cancel: t("common.cancel") },
          onConfirm: () => {
            save.mutate({
              data: {
                salesAccountCode: data.salesAccountCode ?? "200",
                hiddenInvoiceFields: data.hiddenInvoiceFields,
                newInvoicesInXero: inXero,
                version: data.version,
              },
            });
          },
        });
      }}
    />
  );
}

const FORM_FIELDS = Object.values(XeroConnectionResponseHiddenInvoiceFieldsItem);

/** The default account, and which fields of Xero's form the business wants to see. */
function InvoiceSettingsForm({
  data,
  onSaved,
}: {
  data: XeroConnectionResponse;
  onSaved: () => void;
}) {
  const { t } = useTranslation();
  const form = useForm({
    initialValues: {
      salesAccountCode: data.salesAccountCode ?? "200",
      shownFields: FORM_FIELDS.filter((field) => !data.hiddenInvoiceFields.includes(field)),
    },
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
          data: {
            salesAccountCode: values.salesAccountCode.trim(),
            hiddenInvoiceFields: FORM_FIELDS.filter((field) => !values.shownFields.includes(field)),
            newInvoicesInXero: data.newInvoicesInXero,
            version: data.version,
          },
        });
      })}
    >
      <Stack gap="md" align="flex-start">
        <TextInput
          label={t("xero.accountCode")}
          description={t("xero.accountCodeHint")}
          maxLength={10}
          {...form.getInputProps("salesAccountCode")}
        />
        <Checkbox.Group
          label={t("xero.formFields")}
          description={t("xero.formFieldsHint")}
          {...form.getInputProps("shownFields")}
        >
          <Group mt="xs">
            {FORM_FIELDS.map((field) => (
              <Checkbox key={field} value={field} label={t(`xero.formField.${field}`)} />
            ))}
          </Group>
        </Checkbox.Group>
        <Button type="submit" variant="default" loading={save.isPending}>
          {t("common.save")}
        </Button>
      </Stack>
    </form>
  );
}
