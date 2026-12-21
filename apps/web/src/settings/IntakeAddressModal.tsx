import { Button, Code, CopyButton, Group, Modal, Stack, Text } from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useGetInboxAddress } from "../api/generated/endpoints/inbox-address-controller/inbox-address-controller";
import { useReplaceIntakeKey } from "../api/generated/endpoints/lead-source-controller/lead-source-controller";
import type { LeadSourceResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";

/** The address a website form or platform posts its enquiries to (docs/adr/0006-pool-intake.md). */
function intakeAddress(key: string): string {
  return `${window.location.origin}/api/v1/public/enquiries/${key}`;
}

/** A plain form for the website; the hidden field "website" is the honeypot that robots fill. */
function formCode(address: string): string {
  return [
    `<form method="post" action="${address}">`,
    `  <input name="name" placeholder="Name" required>`,
    `  <input name="email" type="email" placeholder="Email">`,
    `  <input name="phone" placeholder="Phone">`,
    `  <textarea name="message" placeholder="How can we help?"></textarea>`,
    `  <label><input name="consentEmail" type="checkbox"> Email me news and offers</label>`,
    `  <label><input name="consentSms" type="checkbox"> Text me news and offers</label>`,
    `  <input name="website" tabindex="-1" autocomplete="off" aria-hidden="true"`,
    `         style="position:absolute;left:-9999px">`,
    `  <button type="submit">Send</button>`,
    `</form>`,
  ].join("\n");
}

function jsonCode(address: string): string {
  return [
    `POST ${address}`,
    `Content-Type: application/json`,
    ``,
    `{ "name": "Aroha Smith", "email": "aroha@example.co.nz", "phone": "021 555 1234",`,
    `  "company": "Kauri Ltd", "message": "Need a deck", "type": "Repair", "detail": "/contact",`,
    `  "consentEmail": true, "consentSms": false }`,
  ].join("\n");
}

function CopyBlock(props: { label: string; text: string }) {
  const { t } = useTranslation();
  return (
    <Stack gap={4}>
      <Group justify="space-between">
        <Text size="sm" fw={600}>
          {props.label}
        </Text>
        <CopyButton value={props.text}>
          {({ copied, copy }) => (
            <Button size="compact-xs" variant="default" onClick={copy}>
              {t(copied ? "sources.copied" : "sources.copy")}
            </Button>
          )}
        </CopyButton>
      </Group>
      <Code block style={{ whiteSpace: "pre-wrap", wordBreak: "break-all" }}>
        {props.text}
      </Code>
    </Stack>
  );
}

/** The mail address of a platform source: mail sent to it becomes an enquiry in the pool (docs/adr/0007). */
function MailAddress({ mailKey }: { mailKey: string }) {
  const { t } = useTranslation();
  const domain = useGetInboxAddress().data?.inboundDomain;
  return domain === undefined ? (
    <Text size="sm" c="dimmed">
      {t("sources.mailNotSetUp")}
    </Text>
  ) : (
    <Stack gap={4}>
      <CopyBlock label={t("sources.mailAddress")} text={`${mailKey}@${domain}`} />
      <Text size="xs" c="dimmed">
        {t("sources.mailNote")}
      </Text>
    </Stack>
  );
}

/** The address and form code of a website or platform source; the key can be replaced. */
export function IntakeAddressModal(props: {
  source: LeadSourceResponse;
  onClose: () => void;
  onChanged: () => void;
}) {
  const { t } = useTranslation();
  const [source, setSource] = useState(props.source);
  const replace = useReplaceIntakeKey({
    mutation: {
      onSuccess: (replaced) => {
        setSource(replaced);
        notifications.show({ color: "green", message: t("sources.keyReplaced") });
        props.onChanged();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const key = source.intakeKey;

  return (
    <Modal
      opened
      onClose={props.onClose}
      size="lg"
      title={t("sources.addressTitle", { name: source.name })}
    >
      <Stack>
        <Text size="sm">
          {t(`sources.connect.${source.kind === "PLATFORM" ? "PLATFORM" : "WEBSITE"}`)}
        </Text>
        {key === undefined ? (
          <Text size="sm" c="dimmed">
            {t("sources.noAddress")}
          </Text>
        ) : (
          <>
            <CopyBlock label={t("sources.address")} text={intakeAddress(key)} />
            <CopyBlock label={t("sources.formCode")} text={formCode(intakeAddress(key))} />
            <CopyBlock label={t("sources.jsonCode")} text={jsonCode(intakeAddress(key))} />
            <Text size="xs" c="dimmed">
              {t("sources.addressNote")}
            </Text>
            {source.intakeMailKey !== undefined && <MailAddress mailKey={source.intakeMailKey} />}
          </>
        )}
        <Group justify="space-between">
          <Button
            variant="default"
            color="red"
            loading={replace.isPending}
            disabled={key === undefined}
            onClick={() => {
              modals.openConfirmModal({
                title: t("sources.replaceKeyTitle"),
                children: <Text size="sm">{t("sources.replaceKeyText")}</Text>,
                labels: { confirm: t("sources.replaceKey"), cancel: t("common.cancel") },
                confirmProps: { color: "red" },
                onConfirm: () => {
                  replace.mutate({ id: source.id, data: { version: source.version } });
                },
              });
            }}
          >
            {t("sources.replaceKey")}
          </Button>
          <Button onClick={props.onClose}>{t("common.close")}</Button>
        </Group>
      </Stack>
    </Modal>
  );
}
