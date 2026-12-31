import { Alert, Button, Group, Loader, Stack, Switch, Text, Textarea, Title } from "@mantine/core";
import { useForm } from "@mantine/form";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import {
  getGetDeliverySettingsQueryKey,
  useGetDeliverySettings,
  useSaveDeliverySettings,
} from "../api/generated/endpoints/tenant-settings-controller/tenant-settings-controller";
import { type DeliverySettingsResponse, Permission } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { invalidateTenantSettings } from "./tenantSettingsCache";
import { useMay } from "../shared/permissions/useMay";

/** One check per line; blank lines are dropped. */
function splitLines(text: string): string[] {
  return text
    .split("\n")
    .map((line) => line.trim())
    .filter((line) => line !== "");
}

/** Whether a finished project asks its customer for a review (docs/adr/0010). */
export function DeliverySettings() {
  const { t } = useTranslation();
  const settings = useGetDeliverySettings();

  return (
    <Stack gap="md">
      <Title order={3}>{t("deliverySettings.title")}</Title>
      <Text size="sm" c="dimmed">
        {t("deliverySettings.intro")}
      </Text>
      {settings.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : settings.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(settings.error))}
            <Button size="xs" variant="default" onClick={() => void settings.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : (
        <DeliveryForm key={settings.data.version} settings={settings.data} />
      )}
    </Stack>
  );
}

function DeliveryForm({ settings }: { settings: DeliverySettingsResponse }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const mayManage = useMay()(Permission.MANAGE_SETTINGS);
  const form = useForm({
    initialValues: {
      reviewAutoRequest: settings.reviewAutoRequest,
      checklistItems: settings.defaultChecklistItems.join("\n"),
    },
    validate: {
      checklistItems: (value) => {
        const lines = splitLines(value);
        if (lines.length > 30) return t("deliverySettings.checklistTooMany");
        return lines.some((line) => line.length > 200)
          ? t("deliverySettings.checklistTooLong")
          : null;
      },
    },
  });
  const save = useSaveDeliverySettings({
    mutation: {
      onSuccess: (saved) => {
        notifications.show({ color: "green", message: t("deliverySettings.saved") });
        queryClient.setQueryData(getGetDeliverySettingsQueryKey(), saved);
        void invalidateTenantSettings(queryClient);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  return (
    <form
      noValidate
      onSubmit={form.onSubmit((values) => {
        save.mutate({
          data: {
            reviewAutoRequest: values.reviewAutoRequest,
            defaultChecklistItems: splitLines(values.checklistItems),
            version: settings.version,
          },
        });
      })}
    >
      <Stack>
        <Switch
          label={t("deliverySettings.autoRequest")}
          description={t("deliverySettings.autoHint")}
          disabled={!mayManage}
          {...form.getInputProps("reviewAutoRequest", { type: "checkbox" })}
        />
        <Textarea
          label={t("deliverySettings.checklistItems")}
          description={t("deliverySettings.checklistHint")}
          autosize
          minRows={5}
          disabled={!mayManage}
          {...form.getInputProps("checklistItems")}
        />
        {mayManage && (
          <Group>
            <Button type="submit" loading={save.isPending}>
              {t("deliverySettings.save")}
            </Button>
          </Group>
        )}
      </Stack>
    </form>
  );
}
