import { Accordion, Button, Code, CopyButton, Group, Modal, Stack, Text } from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import type { TFunction } from "i18next";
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

/** The same form sent with fetch, so the page shows a thank-you message instead of an empty page. */
function scriptCode(address: string): string {
  return [
    `<form id="enquiry-form">`,
    `  <input name="name" placeholder="Name" required>`,
    `  <input name="email" type="email" placeholder="Email">`,
    `  <input name="phone" placeholder="Phone">`,
    `  <textarea name="message" placeholder="How can we help?"></textarea>`,
    `  <input name="website" tabindex="-1" autocomplete="off" aria-hidden="true"`,
    `         style="position:absolute;left:-9999px">`,
    `  <button type="submit">Send</button>`,
    `</form>`,
    `<script>`,
    `  document.getElementById("enquiry-form").addEventListener("submit", async (event) => {`,
    `    event.preventDefault();`,
    `    const form = event.target;`,
    `    let ok = false;`,
    `    try {`,
    `      const response = await fetch("${address}", {`,
    `        method: "POST",`,
    `        headers: { "Content-Type": "application/json" },`,
    `        body: JSON.stringify({ ...Object.fromEntries(new FormData(form)), detail: location.pathname }),`,
    `      });`,
    `      ok = response.ok;`,
    `    } catch (error) {}`,
    `    form.outerHTML = ok`,
    `      ? "<p>Thank you, we will be in touch soon.</p>"`,
    `      : "<p>Sorry, that did not work. Please call or email us.</p>";`,
    `  });`,
    `</script>`,
  ].join("\n");
}

/** The address every Google Ads lead form delivers to; the key in the body picks the source. */
function googleWebhookUrl(): string {
  return `${window.location.origin}/api/v1/public/google-leads`;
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

/** Everything a web developer needs to connect the website form, as one text to send them. */
function developerInstructions(t: TFunction, address: string): string {
  return [
    t("sources.dev.intro"),
    "",
    t("sources.dev.post"),
    address,
    "",
    t("sources.dev.form"),
    formCode(address),
    "",
    t("sources.dev.json"),
    jsonCode(address),
    "",
    t("sources.dev.honeypot"),
  ].join("\n");
}

/** The address, the form code and the JSON example, folded away from people who do not build websites. */
function DeveloperOptions(props: { address: string; website: boolean }) {
  const { t } = useTranslation();
  return (
    <Accordion variant="contained">
      <Accordion.Item value="developer">
        <Accordion.Control>{t("sources.developerOptions")}</Accordion.Control>
        <Accordion.Panel>
          <Stack gap="sm">
            <CopyBlock label={t("sources.address")} text={props.address} />
            {props.website && (
              <>
                <CopyBlock label={t("sources.formCode")} text={formCode(props.address)} />
                <CopyBlock label={t("sources.scriptCode")} text={scriptCode(props.address)} />
              </>
            )}
            <CopyBlock label={t("sources.jsonCode")} text={jsonCode(props.address)} />
            <Text size="xs" c="dimmed">
              {t(props.website ? "sources.addressNote" : "sources.platformAddressNote")}
            </Text>
          </Stack>
        </Accordion.Panel>
      </Accordion.Item>
    </Accordion>
  );
}

/** How a website source is connected: instructions to send to the web developer. */
function WebsiteConnection({ address }: { address: string }) {
  const { t } = useTranslation();
  return (
    <Stack gap="xs">
      <Text size="sm">{t("sources.websiteIntro")}</Text>
      <CopyButton value={developerInstructions(t, address)}>
        {({ copied, copy }) => (
          <Button variant={copied ? "light" : "filled"} onClick={copy} w="fit-content">
            {t(copied ? "sources.instructionsCopied" : "sources.copyInstructions")}
          </Button>
        )}
      </CopyButton>
    </Stack>
  );
}

/** How a platform source is connected: by mail, by a Google Ads lead form, or through the Facebook settings. */
function PlatformConnection({
  source,
  intakeKey,
}: {
  source: LeadSourceResponse;
  intakeKey: string;
}) {
  const { t } = useTranslation();
  return (
    <Stack gap="md">
      <Text size="sm">{t("sources.platformIntro")}</Text>
      {source.intakeMailKey !== undefined && (
        <Stack gap={4}>
          <Text size="sm" fw={700}>
            {t("sources.byMail")}
          </Text>
          <MailAddress mailKey={source.intakeMailKey} />
        </Stack>
      )}
      <Stack gap={4}>
        <Text size="sm" fw={700}>
          {t("sources.googleTitle")}
        </Text>
        <CopyBlock label={t("sources.googleUrl")} text={googleWebhookUrl()} />
        <CopyBlock label={t("sources.googleKey")} text={intakeKey} />
        <Text size="xs" c="dimmed">
          {t("sources.googleNote")}
        </Text>
      </Stack>
      <Stack gap={4}>
        <Text size="sm" fw={700}>
          {t("sources.metaTitle")}
        </Text>
        <Text size="sm">{t("sources.metaNote")}</Text>
      </Stack>
    </Stack>
  );
}

/** How a website or platform source gets its enquiries into the pool; the key can be replaced. */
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
  const platform = source.kind === "PLATFORM";

  return (
    <Modal
      opened
      onClose={props.onClose}
      size="lg"
      title={t("sources.addressTitle", { name: source.name })}
    >
      <Stack>
        {key === undefined ? (
          <Text size="sm" c="dimmed">
            {t("sources.noAddress")}
          </Text>
        ) : (
          <>
            {platform ? (
              <PlatformConnection source={source} intakeKey={key} />
            ) : (
              <WebsiteConnection address={intakeAddress(key)} />
            )}
            <DeveloperOptions address={intakeAddress(key)} website={!platform} />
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
