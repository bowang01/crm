import {
  Alert,
  Button,
  Group,
  Loader,
  Modal,
  Stack,
  Table,
  Text,
  TextInput,
  Title,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { Plus } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  getListEnquiryTypesQueryKey,
  useCreateEnquiryType,
  useDeleteEnquiryType,
  useListEnquiryTypes,
  useUpdateEnquiryType,
} from "../api/generated/endpoints/enquiry-type-controller/enquiry-type-controller";
import type { EnquiryTypeResponse } from "../api/generated/model";
import { ApiError, apiErrorKey } from "../api/http";
import {
  ActiveBadge,
  RowMenu,
  SETTINGS_PAGE_SIZE,
  SettingsPagination,
  UsedBy,
} from "./SettingsRows";
import { previousPageIfEmpty } from "./paging";

/** What customers ask for. Types in use can be hidden, not deleted. */
export function EnquiryTypeSettings() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [page, setPage] = useState(1);
  const [dialog, setDialog] = useState<{ type?: EnquiryTypeResponse }>();
  const types = useListEnquiryTypes({ page, pageSize: SETTINGS_PAGE_SIZE });
  const shownPage = previousPageIfEmpty(page, types.data?.items);
  if (shownPage !== page) setPage(shownPage);
  const refresh = () => queryClient.invalidateQueries({ queryKey: getListEnquiryTypesQueryKey() });
  const showError = (error: unknown) =>
    notifications.show({ color: "red", message: t(apiErrorKey(error)) });
  const update = useUpdateEnquiryType({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("common.saved") });
        void refresh();
      },
      onError: showError,
    },
  });
  const remove = useDeleteEnquiryType({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("common.deleted") });
        void refresh();
      },
      onError: showError,
    },
  });

  return (
    <Stack gap="md">
      <Group justify="space-between">
        <Title order={3}>{t("enquiryType.title")}</Title>
        <Button
          size="xs"
          leftSection={<Plus size={14} />}
          onClick={() => {
            setDialog({});
          }}
        >
          {t("enquiryType.add")}
        </Button>
      </Group>
      <Text size="sm" c="dimmed">
        {t("enquiryType.hint")}
      </Text>
      {types.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : types.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(types.error))}
            <Button size="xs" variant="default" onClick={() => void types.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : types.data.items.length === 0 ? (
        <Text c="dimmed">{t("common.empty")}</Text>
      ) : (
        <Table.ScrollContainer minWidth={400} type="native">
          <Table verticalSpacing="sm">
            <Table.Thead>
              <Table.Tr>
                <Table.Th>{t("common.name")}</Table.Th>
                <Table.Th>{t("settings.used")}</Table.Th>
                <Table.Th>{t("common.status")}</Table.Th>
                <Table.Th w={48} />
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {types.data.items.map((type) => (
                <Table.Tr key={type.id} opacity={type.active ? undefined : 0.6}>
                  <Table.Td fw={600}>{type.name}</Table.Td>
                  <Table.Td>
                    <UsedBy count={type.recordCount} />
                  </Table.Td>
                  <Table.Td>
                    <ActiveBadge active={type.active} />
                  </Table.Td>
                  <Table.Td>
                    <RowMenu
                      name={type.name}
                      active={type.active}
                      inUse={type.inUse}
                      onEdit={() => {
                        setDialog({ type });
                      }}
                      onToggle={() => {
                        update.mutate({
                          id: type.id,
                          data: { name: type.name, active: !type.active, version: type.version },
                        });
                      }}
                      onDelete={() => {
                        remove.mutate({ id: type.id });
                      }}
                    />
                  </Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      )}
      {types.data && <SettingsPagination page={page} total={types.data.total} onChange={setPage} />}
      {types.data?.items.some((type) => type.inUse) && (
        <Text size="sm" c="dimmed">
          {t("settings.inUse")}
        </Text>
      )}
      {dialog && (
        <TypeModal
          type={dialog.type}
          onClose={() => {
            setDialog(undefined);
          }}
          onSaved={() => void refresh()}
        />
      )}
    </Stack>
  );
}

function TypeModal(props: {
  type: EnquiryTypeResponse | undefined;
  onClose: () => void;
  onSaved: () => void;
}) {
  const { t } = useTranslation();
  const { type } = props;
  const form = useForm({
    initialValues: { name: type?.name ?? "" },
    validate: { name: (value) => (value.trim() === "" ? t("common.nameRequired") : null) },
  });
  const done = () => {
    notifications.show({ color: "green", message: t("common.saved") });
    props.onSaved();
    props.onClose();
  };
  const failed = (error: unknown) => {
    if (error instanceof ApiError && error.code === "NAME_TAKEN") {
      form.setFieldError("name", t("settings.taken"));
    } else {
      notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    }
  };
  const create = useCreateEnquiryType({ mutation: { onSuccess: done, onError: failed } });
  const update = useUpdateEnquiryType({ mutation: { onSuccess: done, onError: failed } });

  return (
    <Modal opened onClose={props.onClose} title={t(type ? "enquiryType.edit" : "enquiryType.add")}>
      <form
        noValidate
        onSubmit={form.onSubmit(({ name }) => {
          if (type) {
            update.mutate({
              id: type.id,
              data: { name: name.trim(), active: type.active, version: type.version },
            });
          } else {
            create.mutate({ data: { name: name.trim() } });
          }
        })}
      >
        <Stack>
          <TextInput
            label={t("common.name")}
            required
            maxLength={40}
            data-autofocus
            {...form.getInputProps("name")}
          />
          <Group justify="flex-end">
            <Button variant="default" onClick={props.onClose}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" loading={create.isPending || update.isPending}>
              {t("common.save")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}
