import {
  Alert,
  Badge,
  Button,
  Group,
  Loader,
  Modal,
  SegmentedControl,
  Stack,
  Switch,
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
  getListLeadSourcesQueryKey,
  useCreateLeadSource,
  useDeleteLeadSource,
  useListLeadSources,
  useUpdateLeadSource,
} from "../api/generated/endpoints/lead-source-controller/lead-source-controller";
import type { CreateLeadSourceRequestKind, LeadSourceResponse } from "../api/generated/model";
import { ApiError, apiErrorKey } from "../api/http";
import { IntakeAddressModal } from "./IntakeAddressModal";
import { SourceAssignmentModal } from "./SourceAssignmentModal";
import {
  ActiveBadge,
  RowMenu,
  SETTINGS_PAGE_SIZE,
  SettingsPagination,
  UsedBy,
} from "./SettingsRows";
import { previousPageIfEmpty } from "./paging";

const SOURCE_KINDS: CreateLeadSourceRequestKind[] = ["MANUAL", "WEBSITE", "PLATFORM"];

/** Where customers and leads come from. Sources in use can be hidden, not deleted. */
export function LeadSourceSettings() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [page, setPage] = useState(1);
  const [dialog, setDialog] = useState<{ source?: LeadSourceResponse }>();
  const [address, setAddress] = useState<LeadSourceResponse>();
  const [assigning, setAssigning] = useState<LeadSourceResponse>();
  const sources = useListLeadSources({ page, pageSize: SETTINGS_PAGE_SIZE });
  const shownPage = previousPageIfEmpty(page, sources.data?.items);
  if (shownPage !== page) setPage(shownPage);
  const refresh = () => queryClient.invalidateQueries({ queryKey: getListLeadSourcesQueryKey() });
  const showError = (error: unknown) =>
    notifications.show({ color: "red", message: t(apiErrorKey(error)) });
  const update = useUpdateLeadSource({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("sources.saved") });
        void refresh();
      },
      onError: showError,
    },
  });
  const remove = useDeleteLeadSource({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("sources.deleted") });
        void refresh();
      },
      onError: showError,
    },
  });

  return (
    <Stack gap="md">
      <Group justify="space-between">
        <Title order={3}>{t("sources.title")}</Title>
        <Button
          size="xs"
          leftSection={<Plus size={14} />}
          onClick={() => {
            setDialog({});
          }}
        >
          {t("sources.add")}
        </Button>
      </Group>
      <Text size="sm" c="dimmed">
        {t("sources.intro")}
      </Text>
      {sources.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : sources.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(sources.error))}
            <Button size="xs" variant="default" onClick={() => void sources.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : sources.data.items.length === 0 ? (
        <Text c="dimmed">{t("common.empty")}</Text>
      ) : (
        <Table.ScrollContainer minWidth={400} type="native">
          <Table verticalSpacing="sm">
            <Table.Thead>
              <Table.Tr>
                <Table.Th>{t("common.name")}</Table.Th>
                <Table.Th>{t("sources.kind")}</Table.Th>
                <Table.Th>{t("sources.privacy")}</Table.Th>
                <Table.Th>{t("settings.used")}</Table.Th>
                <Table.Th>{t("common.status")}</Table.Th>
                <Table.Th w={48} />
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {sources.data.items.map((source) => (
                <Table.Tr key={source.id} opacity={source.active ? undefined : 0.6}>
                  <Table.Td>
                    <Text fw={600} size="sm">
                      {source.name}
                    </Text>
                    {source.intakeKey !== undefined && (
                      <Button
                        size="compact-xs"
                        variant="subtle"
                        onClick={() => {
                          setAddress(source);
                        }}
                      >
                        {t("sources.addressButton")}
                      </Button>
                    )}
                  </Table.Td>
                  <Table.Td>
                    {t(`sources.kinds.${source.kind}`)}
                    {source.kind !== "MANUAL" && (
                      <div>
                        <Button
                          size="compact-xs"
                          variant="subtle"
                          onClick={() => {
                            setAssigning(source);
                          }}
                        >
                          {t(`sources.assignModes.${source.assignMode}`)}
                        </Button>
                      </div>
                    )}
                  </Table.Td>
                  <Table.Td>
                    {source.thirdParty ? (
                      <Badge color="yellow">{t("sources.noticeNeeded")}</Badge>
                    ) : (
                      <Text size="sm" c="dimmed">
                        {t("sources.notRequired")}
                      </Text>
                    )}
                  </Table.Td>
                  <Table.Td>
                    <UsedBy count={source.recordCount} />
                  </Table.Td>
                  <Table.Td>
                    <ActiveBadge active={source.active} />
                  </Table.Td>
                  <Table.Td>
                    <RowMenu
                      name={source.name}
                      active={source.active}
                      inUse={source.inUse}
                      onEdit={() => {
                        setDialog({ source });
                      }}
                      onToggle={() => {
                        update.mutate({
                          id: source.id,
                          data: {
                            name: source.name,
                            thirdParty: source.thirdParty,
                            active: !source.active,
                            version: source.version,
                          },
                        });
                      }}
                      onDelete={() => {
                        remove.mutate({ id: source.id });
                      }}
                    />
                  </Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      )}
      {sources.data && (
        <SettingsPagination page={page} total={sources.data.total} onChange={setPage} />
      )}
      {sources.data?.items.some((source) => source.inUse) && (
        <Text size="sm" c="dimmed">
          {t("settings.inUse")}
        </Text>
      )}
      {address && (
        <IntakeAddressModal
          source={address}
          onClose={() => {
            setAddress(undefined);
          }}
          onChanged={() => void refresh()}
        />
      )}
      {assigning && (
        <SourceAssignmentModal
          source={assigning}
          onClose={() => {
            setAssigning(undefined);
          }}
          onSaved={() => void refresh()}
        />
      )}
      {dialog && (
        <SourceModal
          source={dialog.source}
          onClose={() => {
            setDialog(undefined);
          }}
          onSaved={() => void refresh()}
        />
      )}
    </Stack>
  );
}

function SourceModal(props: {
  source: LeadSourceResponse | undefined;
  onClose: () => void;
  onSaved: () => void;
}) {
  const { t } = useTranslation();
  const { source } = props;
  const form = useForm({
    initialValues: {
      name: source?.name ?? "",
      thirdParty: source?.thirdParty ?? false,
      kind: source?.kind ?? "MANUAL",
    },
    validate: {
      name: (value) => (value.trim() === "" ? t("common.nameRequired") : null),
    },
  });
  const done = () => {
    notifications.show({ color: "green", message: t("sources.saved") });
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
  const create = useCreateLeadSource({ mutation: { onSuccess: done, onError: failed } });
  const update = useUpdateLeadSource({ mutation: { onSuccess: done, onError: failed } });

  return (
    <Modal opened onClose={props.onClose} title={t(source ? "sources.edit" : "sources.add")}>
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          const name = values.name.trim();
          if (source) {
            update.mutate({
              id: source.id,
              data: {
                name,
                thirdParty: values.thirdParty,
                active: source.active,
                version: source.version,
              },
            });
          } else {
            create.mutate({
              data: {
                name,
                kind: values.kind,
                thirdParty: values.kind === "PLATFORM" || values.thirdParty,
              },
            });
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
          <div>
            <Text size="sm" fw={500} mb={4}>
              {t("sources.kind")}
            </Text>
            <SegmentedControl
              fullWidth
              // A source keeps its kind: its records arrived that way
              disabled={source !== undefined}
              value={form.values.kind}
              onChange={(value) => {
                form.setFieldValue("kind", value);
                if (value === "PLATFORM") form.setFieldValue("thirdParty", true);
              }}
              data={SOURCE_KINDS.map((value) => ({
                value,
                label: t(`sources.kinds.${value}`),
              }))}
            />
            <Text size="xs" c="dimmed" mt={4}>
              {source ? t("sources.kindFixed") : t(`sources.kindHints.${form.values.kind}`)}
            </Text>
          </div>
          <Switch
            // A platform collects the details itself, so its enquiries always need the notice
            disabled={form.values.kind === "PLATFORM"}
            label={t("sources.thirdParty")}
            description={t("sources.thirdPartyHint")}
            {...form.getInputProps("thirdParty", { type: "checkbox" })}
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
