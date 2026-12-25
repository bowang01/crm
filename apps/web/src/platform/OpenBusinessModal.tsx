import { Alert, Button, Group, Modal, Select, Stack, TextInput } from "@mantine/core";
import { isEmail, isNotEmpty, useForm } from "@mantine/form";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import {
  getListTenantsQueryKey,
  useOpenTenant,
} from "../api/generated/endpoints/platform-controller/platform-controller";
import { OpenTenantRequestStatus } from "../api/generated/model";
import { apiErrorKey } from "../api/http";

interface OpenBusinessModalProps {
  opened: boolean;
  onClose: () => void;
  /** Called with the set-up token when the new admin needs one. */
  onOpened: (setupToken: string | undefined) => void;
}

const DEFAULT_TIME_ZONE = "Pacific/Auckland";

/** Opens a business with its first admin (docs/adr/0017). */
export function OpenBusinessModal({ opened, onClose, onOpened }: OpenBusinessModalProps) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const form = useForm({
    mode: "uncontrolled",
    initialValues: {
      name: "",
      timeZone: DEFAULT_TIME_ZONE,
      status: OpenTenantRequestStatus.TRIAL as OpenTenantRequestStatus,
      adminName: "",
      adminEmail: "",
    },
    validate: {
      name: isNotEmpty(t("common.nameRequired")),
      timeZone: isNotEmpty(t("platform.open.timeZoneRequired")),
      adminName: isNotEmpty(t("common.nameRequired")),
      adminEmail: isEmail(t("signIn.emailInvalid")),
    },
  });
  const open = useOpenTenant({
    mutation: {
      onSuccess: (result) => {
        void queryClient.invalidateQueries({ queryKey: getListTenantsQueryKey() });
        notifications.show({ message: t("platform.open.done") });
        form.reset();
        onClose();
        onOpened(result.setupToken);
      },
    },
  });

  const close = () => {
    open.reset();
    onClose();
  };

  return (
    <Modal opened={opened} onClose={close} title={t("platform.open.title")}>
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          open.mutate({ data: values });
        })}
      >
        <Stack>
          {open.isError && (
            <Alert color="red" role="alert">
              {t(apiErrorKey(open.error))}
            </Alert>
          )}
          <TextInput
            label={t("platform.open.name")}
            withAsterisk
            maxLength={200}
            key={form.key("name")}
            {...form.getInputProps("name")}
          />
          <TextInput
            label={t("platform.open.timeZone")}
            description={t("platform.open.timeZoneHint")}
            withAsterisk
            maxLength={60}
            key={form.key("timeZone")}
            {...form.getInputProps("timeZone")}
          />
          <Select
            label={t("platform.open.status")}
            allowDeselect={false}
            data={[
              { value: OpenTenantRequestStatus.TRIAL, label: t("platform.status.TRIAL") },
              { value: OpenTenantRequestStatus.ACTIVE, label: t("platform.status.ACTIVE") },
            ]}
            key={form.key("status")}
            {...form.getInputProps("status")}
          />
          <TextInput
            label={t("platform.open.adminName")}
            withAsterisk
            maxLength={200}
            key={form.key("adminName")}
            {...form.getInputProps("adminName")}
          />
          <TextInput
            label={t("platform.open.adminEmail")}
            description={t("platform.open.adminEmailHint")}
            type="email"
            withAsterisk
            maxLength={256}
            key={form.key("adminEmail")}
            {...form.getInputProps("adminEmail")}
          />
          <Group justify="flex-end">
            <Button variant="default" onClick={close}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" loading={open.isPending}>
              {t("platform.open.submit")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}
