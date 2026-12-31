import {
  Alert,
  Badge,
  Button,
  Group,
  List,
  Loader,
  PasswordInput,
  SegmentedControl,
  Select,
  Stack,
  Text,
  TextInput,
  Title,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  getGetMailboxQueryKey,
  useConnectMailbox,
  useDisconnectMailbox,
  useGetMailbox,
} from "../api/generated/endpoints/mailbox-connection-controller/mailbox-connection-controller";
import type { MailboxResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDateTime } from "../shared/format";
import {
  defaultPort,
  EMPTY_MAILBOX_FORM,
  lastErrorKey,
  type MailboxFormValues,
  mailboxErrorKey,
  mailboxFieldError,
  mailboxRequest,
} from "./mailboxForm";

/** The business mailbox read over IMAP and sent from over SMTP (docs/adr/0018). */
export function MailboxSettings() {
  const { t } = useTranslation();
  const mailbox = useGetMailbox();
  const [editing, setEditing] = useState(false);
  if (mailbox.isPending) return <Loader size="sm" aria-label={t("common.loading")} />;
  if (mailbox.isError) return <Alert color="red">{t(apiErrorKey(mailbox.error))}</Alert>;
  const data = mailbox.data;

  return (
    <Stack gap="md">
      <Title order={3}>{t("mailboxSettings.title")}</Title>
      <Text size="sm" c="dimmed">
        {t("mailboxSettings.hint")}
      </Text>
      {!data.available ? (
        <Alert color="yellow">{t("mailboxSettings.notAvailable")}</Alert>
      ) : data.connected && !editing ? (
        <MailboxStatus
          mailbox={data}
          onChange={() => {
            setEditing(true);
          }}
        />
      ) : (
        <MailboxForm
          mailbox={data}
          onDone={() => {
            setEditing(false);
          }}
        />
      )}
    </Stack>
  );
}

function MailboxStatus({ mailbox, onChange }: { mailbox: MailboxResponse; onChange: () => void }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatDateTime = useFormatDateTime();
  const disconnect = useDisconnectMailbox({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("mailboxSettings.disconnected") });
        void queryClient.invalidateQueries({ queryKey: getGetMailboxQueryKey() });
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const needsReconnect = mailbox.status === "NEEDS_RECONNECT";
  const lastError = needsReconnect ? undefined : lastErrorKey(mailbox.lastError);

  return (
    <Stack gap="sm">
      <Group gap="sm">
        <Text fw={600}>{mailbox.emailAddress}</Text>
        {mailbox.status !== undefined && (
          <Badge color={needsReconnect ? "red" : "green"} variant="light">
            {t(`mailboxSettings.status.${mailbox.status}`)}
          </Badge>
        )}
      </Group>
      {mailbox.preset !== undefined && (
        <Text size="sm" c="dimmed">
          {t(`mailboxSettings.presets.${mailbox.preset}`)}
        </Text>
      )}
      {needsReconnect && <Alert color="red">{t("mailboxSettings.needsReconnect")}</Alert>}
      <Text size="sm">
        {mailbox.lastSyncedAt === undefined
          ? t("mailboxSettings.notSyncedYet")
          : t("mailboxSettings.lastSynced", { time: formatDateTime(mailbox.lastSyncedAt) })}
      </Text>
      {lastError !== undefined && (
        <Text size="sm" c="orange">
          {t("mailboxSettings.lastError", { reason: t(lastError) })}
        </Text>
      )}
      {mailbox.sentFolderFound === false && (
        <Alert color="yellow">{t("mailboxSettings.noSentFolder")}</Alert>
      )}
      <Group gap="sm">
        <Button variant={needsReconnect ? "filled" : "default"} onClick={onChange}>
          {t(needsReconnect ? "mailboxSettings.replacePassword" : "mailboxSettings.change")}
        </Button>
        <Button
          variant="subtle"
          color="red"
          loading={disconnect.isPending}
          onClick={() => {
            modals.openConfirmModal({
              title: t("mailboxSettings.disconnectTitle"),
              children: <Text size="sm">{t("mailboxSettings.disconnectText")}</Text>,
              labels: { confirm: t("mailboxSettings.disconnect"), cancel: t("common.cancel") },
              confirmProps: { color: "red" },
              onConfirm: () => {
                disconnect.mutate();
              },
            });
          }}
        >
          {t("mailboxSettings.disconnect")}
        </Button>
      </Group>
    </Stack>
  );
}

/** The values a change starts from: what is stored, without the password, which is never sent back. */
function initialValues(mailbox: MailboxResponse): MailboxFormValues {
  if (!mailbox.connected) return EMPTY_MAILBOX_FORM;
  return {
    preset: mailbox.preset ?? "GMAIL",
    emailAddress: mailbox.emailAddress ?? "",
    username: mailbox.username === mailbox.emailAddress ? "" : (mailbox.username ?? ""),
    password: "",
    imapHost: mailbox.preset === "OTHER" ? (mailbox.imapHost ?? "") : "",
    imapPort: String(mailbox.preset === "OTHER" ? (mailbox.imapPort ?? 993) : 993),
    imapSecurity: mailbox.preset === "OTHER" ? (mailbox.imapSecurity ?? "TLS") : "TLS",
    smtpHost: mailbox.preset === "OTHER" ? (mailbox.smtpHost ?? "") : "",
    smtpPort: String(mailbox.preset === "OTHER" ? (mailbox.smtpPort ?? 465) : 465),
    smtpSecurity: mailbox.preset === "OTHER" ? (mailbox.smtpSecurity ?? "TLS") : "TLS",
  };
}

function MailboxForm({ mailbox, onDone }: { mailbox: MailboxResponse; onDone: () => void }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const check =
    (field: keyof MailboxFormValues) =>
    (_: unknown, values: MailboxFormValues): string | null => {
      const key = mailboxFieldError(values, field);
      return key === null ? null : t(key);
    };
  const form = useForm<MailboxFormValues>({
    initialValues: initialValues(mailbox),
    validate: {
      emailAddress: check("emailAddress"),
      password: check("password"),
      imapHost: check("imapHost"),
      imapPort: check("imapPort"),
      smtpHost: check("smtpHost"),
      smtpPort: check("smtpPort"),
    },
  });
  const connect = useConnectMailbox({
    mutation: {
      onSuccess: (saved) => {
        queryClient.setQueryData(getGetMailboxQueryKey(), saved);
        notifications.show({ color: "green", message: t("mailboxSettings.connected") });
        onDone();
      },
      onError: (error) => {
        notifications.show({
          color: "red",
          message: t(mailboxErrorKey(error, apiErrorKey(error))),
          autoClose: 10000,
        });
      },
    },
  });
  const securityOptions = (["TLS", "STARTTLS"] as const).map((value) => ({
    value,
    label: t(`mailboxSettings.securities.${value}`),
  }));
  const server = (kind: "imap" | "smtp") => {
    const host = kind === "imap" ? "imapHost" : "smtpHost";
    const port = kind === "imap" ? "imapPort" : "smtpPort";
    const security = kind === "imap" ? "imapSecurity" : "smtpSecurity";
    return (
      <Stack gap={4}>
        <Text size="sm" fw={600}>
          {t(`mailboxSettings.${kind}`)}
        </Text>
        <Group gap="sm" align="flex-start" grow>
          <TextInput label={t("mailboxSettings.host")} {...form.getInputProps(host)} />
          <TextInput
            label={t("mailboxSettings.port")}
            inputMode="numeric"
            maw={120}
            {...form.getInputProps(port)}
          />
          <Select
            label={t("mailboxSettings.security")}
            data={securityOptions}
            allowDeselect={false}
            maw={160}
            value={form.values[security]}
            onChange={(value) => {
              if (value === null) return;
              form.setFieldValue(security, value);
              form.setFieldValue(port, defaultPort(kind, value));
            }}
          />
        </Group>
      </Stack>
    );
  };

  return (
    <form
      noValidate
      onSubmit={form.onSubmit((values) => {
        connect.mutate({ data: mailboxRequest(values) });
      })}
    >
      <Stack gap="sm" maw={640}>
        <SegmentedControl
          aria-label={t("mailboxSettings.preset")}
          data={(["GMAIL", "OTHER"] as const).map((value) => ({
            value,
            label: t(`mailboxSettings.presets.${value}`),
          }))}
          {...form.getInputProps("preset")}
        />
        <TextInput
          label={t("mailboxSettings.email")}
          type="email"
          autoComplete="off"
          required
          {...form.getInputProps("emailAddress")}
        />
        {form.values.preset === "GMAIL" && (
          <Alert color="blue" title={t("mailboxSettings.gmailSteps.title")}>
            <List type="ordered" size="sm" spacing={4}>
              <List.Item>{t("mailboxSettings.gmailSteps.one")}</List.Item>
              <List.Item>{t("mailboxSettings.gmailSteps.two")}</List.Item>
              <List.Item>{t("mailboxSettings.gmailSteps.three")}</List.Item>
            </List>
          </Alert>
        )}
        <PasswordInput
          label={t("mailboxSettings.password")}
          description={t("mailboxSettings.passwordHint")}
          autoComplete="new-password"
          required
          {...form.getInputProps("password")}
        />
        {form.values.preset === "OTHER" && (
          <>
            <TextInput
              label={t("mailboxSettings.username")}
              description={t("mailboxSettings.usernameHint")}
              autoComplete="off"
              {...form.getInputProps("username")}
            />
            {server("imap")}
            {server("smtp")}
          </>
        )}
        <Group gap="sm">
          <Button type="submit" loading={connect.isPending}>
            {t("mailboxSettings.connect")}
          </Button>
          {mailbox.connected && (
            <Button variant="default" onClick={onDone} disabled={connect.isPending}>
              {t("mailboxSettings.cancel")}
            </Button>
          )}
        </Group>
      </Stack>
    </form>
  );
}
