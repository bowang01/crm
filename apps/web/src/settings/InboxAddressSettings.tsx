import { Alert, Button, Code, CopyButton, Group, Loader, Stack, Text, Title } from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import {
  getGetInboxAddressQueryKey,
  useGetInboxAddress,
  useReplaceInboxAddress,
} from "../api/generated/endpoints/inbox-address-controller/inbox-address-controller";
import { apiErrorKey } from "../api/http";

/** The address people (and forwarding rules) send mail to so it lands in the inbox. */
export function InboxAddressSettings() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const address = useGetInboxAddress();
  const replace = useReplaceInboxAddress({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("inboxSettings.replaced") });
        void queryClient.invalidateQueries({ queryKey: getGetInboxAddressQueryKey() });
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  if (address.isPending) return <Loader size="sm" aria-label={t("common.loading")} />;
  if (address.isError) return <Alert color="red">{t(apiErrorKey(address.error))}</Alert>;
  const { key, inboundDomain } = address.data;
  const full = inboundDomain === undefined ? undefined : `${key}@${inboundDomain}`;

  return (
    <Stack gap="md">
      <Title order={3}>{t("inboxSettings.title")}</Title>
      <Text size="sm" c="dimmed">
        {t("inboxSettings.hint")}
      </Text>
      {full === undefined ? (
        <Alert color="yellow">{t("inboxSettings.notSetUp")}</Alert>
      ) : (
        <Group justify="space-between" wrap="nowrap">
          <Code style={{ wordBreak: "break-all" }}>{full}</Code>
          <CopyButton value={full}>
            {({ copied, copy }) => (
              <Button size="compact-xs" variant="default" onClick={copy}>
                {t(copied ? "sources.copied" : "sources.copy")}
              </Button>
            )}
          </CopyButton>
        </Group>
      )}
      <Text size="xs" c="dimmed">
        {t("inboxSettings.note")}
      </Text>
      <div>
        <Button
          variant="default"
          loading={replace.isPending}
          onClick={() => {
            modals.openConfirmModal({
              title: t("inboxSettings.replaceTitle"),
              children: <Text size="sm">{t("inboxSettings.replaceText")}</Text>,
              labels: { confirm: t("inboxSettings.replace"), cancel: t("common.cancel") },
              confirmProps: { color: "red" },
              onConfirm: () => {
                replace.mutate();
              },
            });
          }}
        >
          {t("inboxSettings.replace")}
        </Button>
      </div>
    </Stack>
  );
}
