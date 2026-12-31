import {
  Alert,
  Badge,
  Button,
  Group,
  Loader,
  Modal,
  Select,
  Stack,
  Table,
  Text,
  Title,
} from "@mantine/core";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  getListManagedMembersQueryKey,
  getListMembersQueryKey,
  useChangeMemberRole,
  useListManagedMembers,
} from "../api/generated/endpoints/member-controller/member-controller";
import {
  getListRolesQueryKey,
  useListRoles,
} from "../api/generated/endpoints/role-controller/role-controller";
import {
  getGetSessionQueryKey,
  useGetSession,
} from "../api/generated/endpoints/session-controller/session-controller";
import type { ManagedMemberResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useIsAdmin, useMayGiveRole } from "../shared/permissions/useMay";
import { mayChangeRoleOf, needsTeam, roleChoices } from "./roleRules";
import { SETTINGS_PAGE_SIZE, SettingsPagination } from "./SettingsRows";
import { previousPageIfEmpty } from "./paging";

/** Who works in the business and with which role; MANAGE_MEMBERS changes the role. */
export function MemberSettings() {
  const { t } = useTranslation();
  const [page, setPage] = useState(1);
  const [editing, setEditing] = useState<string>();
  const members = useListManagedMembers({ page, pageSize: SETTINGS_PAGE_SIZE });
  // Read from the list each time, so a refetch after a failed save gives the modal the new version
  const editingMember = members.data?.items.find((member) => member.id === editing);
  const shownPage = previousPageIfEmpty(page, members.data?.items);
  if (shownPage !== page) setPage(shownPage);
  const userId = useGetSession().data?.user.id ?? "";
  const actor = { userId, admin: useIsAdmin() };
  const mayGive = useMayGiveRole();
  // The member's role now decides whether the actor may touch it; the same list the modal offers
  const roles = useListRoles({ pageSize: 100 });
  const roleOf = (member: ManagedMemberResponse) =>
    roles.data?.items.find((role) => role.id === member.roleId);

  return (
    <Stack gap="md">
      <Title order={3}>{t("members.title")}</Title>
      <Text size="sm" c="dimmed">
        {t("members.intro")}
      </Text>
      {members.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : members.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(members.error))}
            <Button size="xs" variant="default" onClick={() => void members.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : (
        <Table.ScrollContainer minWidth={640} type="native">
          <Table verticalSpacing="sm">
            <Table.Thead>
              <Table.Tr>
                <Table.Th>{t("common.name")}</Table.Th>
                <Table.Th>{t("members.email")}</Table.Th>
                <Table.Th>{t("members.role")}</Table.Th>
                <Table.Th>{t("members.team")}</Table.Th>
                <Table.Th>{t("common.status")}</Table.Th>
                <Table.Th />
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {members.data.items.map((member) => (
                <Table.Tr key={member.id} opacity={member.status === "ACTIVE" ? undefined : 0.65}>
                  <Table.Td fw={600}>
                    {member.id === userId
                      ? t("members.nameYou", { name: member.name })
                      : member.name}
                  </Table.Td>
                  <Table.Td>{member.email}</Table.Td>
                  <Table.Td>{member.roleName}</Table.Td>
                  <Table.Td>
                    {member.team?.name ?? (
                      <Text span c="dimmed" size="sm">
                        {t("members.noTeam")}
                      </Text>
                    )}
                  </Table.Td>
                  <Table.Td>
                    <Badge color={member.status === "ACTIVE" ? "teal" : "gray"}>
                      {t(`members.status.${member.status}`)}
                    </Badge>
                  </Table.Td>
                  <Table.Td>
                    {mayChangeRoleOf(actor, member, roleOf(member), mayGive) && (
                      <Button
                        size="xs"
                        variant="default"
                        onClick={() => {
                          setEditing(member.id);
                        }}
                      >
                        {t("members.changeRole")}
                      </Button>
                    )}
                  </Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      )}
      {members.data && (
        <SettingsPagination page={page} total={members.data.total} onChange={setPage} />
      )}
      {editingMember && (
        <ChangeRoleModal
          member={editingMember}
          onClose={() => {
            setEditing(undefined);
          }}
        />
      )}
    </Stack>
  );
}

function ChangeRoleModal(props: { member: ManagedMemberResponse; onClose: () => void }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const { member } = props;
  const roles = useListRoles({ pageSize: 100 });
  const [roleId, setRoleId] = useState(member.roleId);
  const mayGive = useMayGiveRole();
  const choices = roleChoices(roles.data?.items ?? [], mayGive);
  const chosen = choices.find((role) => role.id === roleId);
  const change = useChangeMemberRole({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("members.roleSaved") });
        void queryClient.invalidateQueries({ queryKey: getListManagedMembersQueryKey() });
        void queryClient.invalidateQueries({ queryKey: getListMembersQueryKey() });
        void queryClient.invalidateQueries({ queryKey: getListRolesQueryKey() });
        // An admin who gave up the Admin role now has fewer permissions
        void queryClient.invalidateQueries({ queryKey: getGetSessionQueryKey() });
        props.onClose();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
        void queryClient.invalidateQueries({ queryKey: getListManagedMembersQueryKey() });
      },
    },
  });

  return (
    <Modal
      opened
      onClose={props.onClose}
      title={t("members.changeRoleTitle", { name: member.name })}
    >
      <Stack>
        {roles.isPending ? (
          <Loader size="sm" aria-label={t("common.loading")} />
        ) : roles.isError ? (
          <Alert color="red">{t(apiErrorKey(roles.error))}</Alert>
        ) : (
          <Select
            label={t("members.role")}
            allowDeselect={false}
            comboboxProps={{ withinPortal: true }}
            value={roleId}
            onChange={(value) => {
              if (value !== null) setRoleId(value);
            }}
            data={choices.map((role) => ({ value: role.id, label: role.name }))}
          />
        )}
        {chosen !== undefined &&
          !chosen.admin &&
          needsTeam(chosen) &&
          member.team === undefined && (
            <Alert color="blue">{t("members.teamHint", { name: member.name })}</Alert>
          )}
        <Group justify="flex-end">
          <Button variant="default" onClick={props.onClose}>
            {t("common.cancel")}
          </Button>
          <Button
            loading={change.isPending}
            disabled={roleId === member.roleId || chosen === undefined}
            onClick={() => {
              change.mutate({ id: member.id, data: { roleId, version: member.version } });
            }}
          >
            {t("common.save")}
          </Button>
        </Group>
      </Stack>
    </Modal>
  );
}
