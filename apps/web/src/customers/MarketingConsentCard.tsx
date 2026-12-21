import { Alert, Anchor, Badge, Button, Card, Group, Stack, Text, Title } from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  getListCustomerConsentChangesQueryKey,
  useListCustomerConsentChanges,
  useRecordCustomerConsent,
} from "../api/generated/endpoints/customer-controller/customer-controller";
import type { CustomerResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDateTime } from "../shared/format";
import { replaceCustomer } from "./customerCache";

const CHANNELS = ["EMAIL", "SMS"] as const;
const SHOWN = 3;

/** Whether the person agreed to marketing on each channel, and the history that proves it. */
export function MarketingConsentCard({ customer }: { customer: CustomerResponse }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatDateTime = useFormatDateTime();
  const [showAll, setShowAll] = useState(false);
  const history = useListCustomerConsentChanges(customer.id, { pageSize: showAll ? 100 : SHOWN });
  const record = useRecordCustomerConsent({
    mutation: {
      onSuccess: (changed) => {
        notifications.show({ color: "green", message: t("consent.recorded") });
        void replaceCustomer(queryClient, changed);
        void queryClient.invalidateQueries({
          queryKey: getListCustomerConsentChangesQueryKey(customer.id),
        });
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const changes = history.data?.items ?? [];

  return (
    <Card withBorder radius="md" padding="lg">
      <Title order={4} mb="sm">
        {t("consent.title")}
      </Title>
      <Stack gap="xs">
        {CHANNELS.map((channel) => {
          const value = channel === "EMAIL" ? customer.emailConsent : customer.smsConsent;
          const next = value === "SUBSCRIBED" ? "UNSUBSCRIBED" : "SUBSCRIBED";
          const label = t(`consent.channels.${channel}`);
          return (
            <Group key={channel} justify="space-between">
              <Group gap="sm">
                <Text size="sm" w={60}>
                  {label}
                </Text>
                <Badge variant="light" color={value === "SUBSCRIBED" ? "green" : "gray"}>
                  {t(`consent.values.${value ?? "NOT_ASKED"}`)}
                </Badge>
              </Group>
              <Button
                size="compact-xs"
                variant="default"
                loading={record.isPending && record.variables.data.channel === channel}
                aria-label={t(`consent.actionFor.${next}`, { channel: label })}
                onClick={() => {
                  modals.openConfirmModal({
                    title: t(`consent.actionFor.${next}`, { channel: label }),
                    children: (
                      <Text size="sm">{t(`consent.confirm.${next}`, { name: customer.name })}</Text>
                    ),
                    labels: { confirm: t(`consent.action.${next}`), cancel: t("common.cancel") },
                    onConfirm: () => {
                      record.mutate({ id: customer.id, data: { channel, consent: next } });
                    },
                  });
                }}
              >
                {t(`consent.action.${next}`)}
              </Button>
            </Group>
          );
        })}
      </Stack>
      {history.isError && (
        <Alert color="red" mt="sm">
          {t(apiErrorKey(history.error))}
        </Alert>
      )}
      {changes.length > 0 && (
        <Stack gap={2} mt="md">
          {changes.map((change) => (
            <Text key={change.id} size="xs" c="dimmed">
              {[
                formatDateTime(change.changedAt),
                `${t(`consent.channels.${change.channel}`)}: ${t(`consent.values.${change.consent}`)}`,
                t(`consent.origins.${change.origin}`),
                change.byName,
              ]
                .filter(Boolean)
                .join(" · ")}
            </Text>
          ))}
          {!showAll && (history.data?.total ?? 0) > SHOWN && (
            <Anchor
              component="button"
              type="button"
              size="xs"
              ta="left"
              onClick={() => {
                setShowAll(true);
              }}
            >
              {t("consent.showAll")}
            </Anchor>
          )}
        </Stack>
      )}
    </Card>
  );
}
