import {
  Alert,
  Badge,
  Button,
  Group,
  Loader,
  Modal,
  Stack,
  Table,
  Text,
  TextInput,
  Title,
  Tooltip,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { Plus } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  getListManagedMembersQueryKey,
  getListMembersQueryKey,
} from "../api/generated/endpoints/member-controller/member-controller";
import {
  getListTeamsQueryKey,
  useCreateTeam,
  useDeleteTeam,
  useListTeams,
  useRenameTeam,
} from "../api/generated/endpoints/team-controller/team-controller";
import type { TeamResponse } from "../api/generated/model";
import { ApiError, apiErrorKey } from "../api/http";
import { SETTINGS_PAGE_SIZE, SettingsPagination } from "./SettingsRows";
import { previousPageIfEmpty } from "./paging";

/** The teams of the business, for MANAGE_MEMBERS (docs/adr/0023). A team with members cannot be deleted. */
export function TeamSettings() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [page, setPage] = useState(1);
  // undefined: closed; null: a new team; a team: renaming it
  const [editing, setEditing] = useState<TeamResponse | null>();
  const teams = useListTeams({ page, pageSize: SETTINGS_PAGE_SIZE });
  const shownPage = previousPageIfEmpty(page, teams.data?.items);
  if (shownPage !== page) setPage(shownPage);
  const remove = useDeleteTeam({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("teams.deleted") });
        void queryClient.invalidateQueries({ queryKey: getListTeamsQueryKey() });
      },
      onError: (error) => {
        const inUse = error instanceof ApiError && error.code === "IN_USE";
        notifications.show({
          color: "red",
          message: inUse ? t("teams.inUse") : t(apiErrorKey(error)),
        });
        void queryClient.invalidateQueries({ queryKey: getListTeamsQueryKey() });
      },
    },
  });

  return (
    <Stack gap="md">
      <Group justify="space-between" align="flex-start">
        <div>
          <Title order={3}>{t("teams.title")}</Title>
          <Text size="sm" c="dimmed">
            {t("teams.intro")}
          </Text>
        </div>
        <Button
          leftSection={<Plus size={16} />}
          onClick={() => {
            setEditing(null);
          }}
        >
          {t("teams.add")}
        </Button>
      </Group>
      {teams.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : teams.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(teams.error))}
            <Button size="xs" variant="default" onClick={() => void teams.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : teams.data.items.length === 0 ? (
        <Text c="dimmed" size="sm">
          {t("teams.empty")}
        </Text>
      ) : (
        <Table verticalSpacing="sm">
          <Table.Thead>
            <Table.Tr>
              <Table.Th>{t("teams.name")}</Table.Th>
              <Table.Th>{t("teams.members")}</Table.Th>
              <Table.Th />
            </Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {teams.data.items.map((team) => (
              <Table.Tr key={team.id}>
                <Table.Td fw={600}>
                  <Group gap="xs">
                    {team.name}
                    {team.noManager && (
                      <Tooltip label={t("teams.noManagerHint")} withArrow>
                        <Badge color="yellow" variant="light">
                          {t("teams.noManager")}
                        </Badge>
                      </Tooltip>
                    )}
                  </Group>
                </Table.Td>
                <Table.Td>{team.memberCount}</Table.Td>
                <Table.Td>
                  <Group gap="xs" justify="flex-end" wrap="nowrap">
                    <Button
                      size="xs"
                      variant="default"
                      onClick={() => {
                        setEditing(team);
                      }}
                    >
                      {t("teams.rename")}
                    </Button>
                    <Tooltip label={t("teams.inUse")} disabled={team.memberCount === 0} withArrow>
                      <Button
                        size="xs"
                        variant="subtle"
                        color="red"
                        disabled={team.memberCount > 0}
                        loading={remove.isPending && remove.variables.id === team.id}
                        onClick={() => {
                          modals.openConfirmModal({
                            title: t("teams.deleteTitle", { name: team.name }),
                            children: <Text size="sm">{t("teams.deleteText")}</Text>,
                            labels: { confirm: t("teams.delete"), cancel: t("common.cancel") },
                            confirmProps: { color: "red" },
                            onConfirm: () => {
                              remove.mutate({ id: team.id });
                            },
                          });
                        }}
                      >
                        {t("teams.delete")}
                      </Button>
                    </Tooltip>
                  </Group>
                </Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      )}
      {teams.data && <SettingsPagination page={page} total={teams.data.total} onChange={setPage} />}
      {editing !== undefined && (
        <TeamModal
          team={editing}
          onClose={() => {
            setEditing(undefined);
          }}
        />
      )}
    </Stack>
  );
}

/** Adds a team (team null) or renames one. */
function TeamModal(props: { team: TeamResponse | null; onClose: () => void }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const { team } = props;
  const form = useForm({
    mode: "controlled",
    initialValues: { name: team?.name ?? "" },
    validate: { name: (value) => (value.trim() === "" ? t("teams.nameRequired") : null) },
  });
  const done = () => {
    notifications.show({ color: "green", message: t("teams.saved") });
    void queryClient.invalidateQueries({ queryKey: getListTeamsQueryKey() });
    // Members show their team's name
    void queryClient.invalidateQueries({ queryKey: getListManagedMembersQueryKey() });
    void queryClient.invalidateQueries({ queryKey: getListMembersQueryKey() });
    props.onClose();
  };
  const failed = (error: unknown) => {
    if (error instanceof ApiError && error.code === "NAME_TAKEN") {
      form.setFieldError("name", t("settings.taken"));
      return;
    }
    notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    void queryClient.invalidateQueries({ queryKey: getListTeamsQueryKey() });
  };
  const create = useCreateTeam({ mutation: { onSuccess: done, onError: failed } });
  const rename = useRenameTeam({ mutation: { onSuccess: done, onError: failed } });

  return (
    <Modal
      opened
      onClose={props.onClose}
      title={team === null ? t("teams.addTitle") : t("teams.renameTitle", { name: team.name })}
    >
      <form
        onSubmit={form.onSubmit((values) => {
          const name = values.name.trim();
          if (team === null) {
            create.mutate({ data: { name } });
          } else {
            rename.mutate({ id: team.id, data: { name, version: team.version } });
          }
        })}
      >
        <Stack>
          <TextInput
            label={t("teams.name")}
            required
            maxLength={100}
            data-autofocus
            {...form.getInputProps("name")}
          />
          <Group justify="flex-end">
            <Button variant="default" onClick={props.onClose}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" loading={create.isPending || rename.isPending}>
              {t("common.save")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}
