import {
  Alert,
  Badge,
  Button,
  Code,
  CopyButton,
  Group,
  Loader,
  Modal,
  Select,
  Stack,
  Table,
  Text,
  TextInput,
  Title,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { UserPlus } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  getListManagedMembersQueryKey,
  getListMembersQueryKey,
  useCancelInvitation,
  useChangeMemberRole,
  useInviteMember,
  useListManagedMembers,
  useResendInvitation,
} from "../api/generated/endpoints/member-controller/member-controller";
import {
  getListRolesQueryKey,
  useListRoles,
} from "../api/generated/endpoints/role-controller/role-controller";
import {
  getGetSessionQueryKey,
  useGetSession,
} from "../api/generated/endpoints/session-controller/session-controller";
import type { InvitationResponse, ManagedMemberResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { setupLinkUrl } from "../platform/setupLink";
import { useIsAdmin, useMayGiveRole } from "../shared/permissions/useMay";
import { mayChangeRoleOf, mayHandleInvitationOf, needsTeam, roleChoices } from "./roleRules";
import { SETTINGS_PAGE_SIZE, SettingsPagination } from "./SettingsRows";
import { previousPageIfEmpty } from "./paging";

/**
 * Who works in the business and with which role; MANAGE_MEMBERS changes the role and invites people
 * (docs/adr/0022-member-invitations.md).
 */
export function MemberSettings() {
  const { t } = useTranslation();
  const [page, setPage] = useState(1);
  const [editing, setEditing] = useState<string>();
  const [inviting, setInviting] = useState(false);
  const [shownLink, setShownLink] = useState<ShownLink>();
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
      <Group justify="space-between" align="flex-start">
        <div>
          <Title order={3}>{t("members.title")}</Title>
          <Text size="sm" c="dimmed">
            {t("members.intro")}
          </Text>
        </div>
        <Button
          leftSection={<UserPlus size={16} />}
          onClick={() => {
            setInviting(true);
          }}
        >
          {t("members.invite")}
        </Button>
      </Group>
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
                    {mayHandleInvitationOf(member, roleOf(member), mayGive) && (
                      <InvitationActions member={member} onLink={setShownLink} />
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
      {inviting && (
        <InviteMemberModal
          onClose={() => {
            setInviting(false);
          }}
          onLink={setShownLink}
        />
      )}
      <InvitationLinkModal
        link={shownLink}
        onClose={() => {
          setShownLink(undefined);
        }}
      />
    </Stack>
  );
}

/** A set-up link just made, to show once, and whether the email with it went out. */
interface ShownLink {
  email: string;
  token: string;
  emailSent: boolean;
}

/** After an invitation: the link for somebody new, or a short message for somebody who already signs in. */
function useShowInvitation(onLink: (link: ShownLink) => void) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  return (email: string, answer: InvitationResponse, message: string) => {
    void queryClient.invalidateQueries({ queryKey: getListManagedMembersQueryKey() });
    if (answer.setupToken !== undefined) {
      onLink({ email, token: answer.setupToken, emailSent: answer.emailSent });
    } else if (answer.emailSent) {
      notifications.show({ color: "green", message });
    } else {
      notifications.show({ color: "yellow", message: t("members.addedNoEmail", { email }) });
    }
  };
}

function InviteMemberModal(props: { onClose: () => void; onLink: (link: ShownLink) => void }) {
  const { t } = useTranslation();
  const roles = useListRoles({ pageSize: 100 });
  const mayGive = useMayGiveRole();
  const choices = roleChoices(roles.data?.items ?? [], mayGive);
  const show = useShowInvitation(props.onLink);
  const form = useForm({
    mode: "controlled",
    initialValues: { name: "", email: "", roleId: "" },
    validate: {
      name: (value) => (value.trim() === "" ? t("members.nameRequired") : null),
      email: (value) => (/^\S+@\S+\.\S+$/.test(value.trim()) ? null : t("members.emailInvalid")),
      roleId: (value) => (value === "" ? t("members.roleRequired") : null),
    },
  });
  const invite = useInviteMember({
    mutation: {
      onSuccess: (answer, { data }) => {
        show(data.email, answer, t("members.invited", { email: data.email }));
        props.onClose();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });

  return (
    <Modal opened onClose={props.onClose} title={t("members.inviteTitle")}>
      <form
        onSubmit={form.onSubmit((values) => {
          invite.mutate({
            data: { name: values.name.trim(), email: values.email.trim(), roleId: values.roleId },
          });
        })}
      >
        <Stack>
          <Text size="sm" c="dimmed">
            {t("members.inviteIntro")}
          </Text>
          <TextInput
            label={t("members.inviteName")}
            required
            maxLength={200}
            {...form.getInputProps("name")}
          />
          <TextInput
            label={t("members.inviteEmail")}
            type="email"
            required
            maxLength={256}
            {...form.getInputProps("email")}
          />
          {roles.isError ? (
            <Alert color="red">{t(apiErrorKey(roles.error))}</Alert>
          ) : (
            <Select
              label={t("members.role")}
              required
              disabled={roles.isPending}
              comboboxProps={{ withinPortal: true }}
              data={choices.map((role) => ({ value: role.id, label: role.name }))}
              {...form.getInputProps("roleId")}
            />
          )}
          <Group justify="flex-end">
            <Button variant="default" onClick={props.onClose}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" loading={invite.isPending}>
              {t("members.inviteSend")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}

/** Resend or cancel an invitation that was not accepted yet. */
function InvitationActions(props: {
  member: ManagedMemberResponse;
  onLink: (link: ShownLink) => void;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const { member } = props;
  const show = useShowInvitation(props.onLink);
  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: getListManagedMembersQueryKey() });
  };
  const resend = useResendInvitation({
    mutation: {
      onSuccess: (answer) => {
        show(member.email, answer, t("members.resent"));
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
        refresh();
      },
    },
  });
  const cancel = useCancelInvitation({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("members.cancelled") });
        refresh();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
        refresh();
      },
    },
  });

  return (
    <Group gap="xs" wrap="nowrap">
      <Button
        size="xs"
        variant="default"
        loading={resend.isPending}
        onClick={() => {
          resend.mutate({ id: member.id });
        }}
      >
        {t("members.resend")}
      </Button>
      <Button
        size="xs"
        variant="subtle"
        color="red"
        loading={cancel.isPending}
        onClick={() => {
          modals.openConfirmModal({
            title: t("members.cancelTitle", { name: member.name }),
            children: <Text size="sm">{t("members.cancelText")}</Text>,
            labels: { confirm: t("members.cancelInvitation"), cancel: t("members.keepInvitation") },
            confirmProps: { color: "red" },
            onConfirm: () => {
              cancel.mutate({ id: member.id });
            },
          });
        }}
      >
        {t("members.cancelInvitation")}
      </Button>
    </Group>
  );
}

/** Shows a new set-up link once: it is not stored, so it cannot be shown again (docs/adr/0022). */
function InvitationLinkModal(props: { link: ShownLink | undefined; onClose: () => void }) {
  const { t } = useTranslation();
  const { link } = props;
  const url = link === undefined ? "" : setupLinkUrl(window.location.origin, link.token);

  return (
    <Modal
      opened={link !== undefined}
      onClose={props.onClose}
      title={t("members.link.title")}
      size="lg"
    >
      {link !== undefined && (
        <Stack>
          <Alert color={link.emailSent ? "teal" : "yellow"}>
            {t(link.emailSent ? "members.link.sent" : "members.link.notSent", {
              email: link.email,
            })}
          </Alert>
          <Text size="sm">{t("members.link.intro")}</Text>
          <Code block style={{ wordBreak: "break-all" }}>
            {url}
          </Code>
          <Text size="sm" c="dimmed">
            {t("members.link.once")}
          </Text>
          <Group justify="flex-end">
            <CopyButton value={url}>
              {({ copied, copy }) => (
                <Button variant="default" onClick={copy}>
                  {t(copied ? "platform.link.copied" : "platform.link.copy")}
                </Button>
              )}
            </CopyButton>
            <Button onClick={props.onClose}>{t("common.close")}</Button>
          </Group>
        </Stack>
      )}
    </Modal>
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
