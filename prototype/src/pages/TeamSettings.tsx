import {
  ActionIcon,
  Alert,
  Badge,
  Button,
  Checkbox,
  Group,
  Menu,
  Select,
  Table,
  Text,
  TextInput,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { modals } from "@mantine/modals";
import { Ellipsis, Pencil, Plus, Trash2 } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useTime } from "../format";
import { FormModal, useRules } from "../forms";
import {
  ADMIN,
  HAND_OVER,
  type Membership,
  type MemberStatus,
  needsTeam,
  type Role,
  type RoleRules,
  SCOPES,
  SWITCHES,
  type Team,
} from "../model";
import { userName, useStore } from "../store";
import { toast } from "../toast";
import { Muted, Panel, Person } from "../ui";

const STATUS_COLOR: Record<MemberStatus, string> = {
  ACTIVE: "teal",
  INVITED: "orange",
  DEACTIVATED: "gray",
};
const ORDER: MemberStatus[] = ["ACTIVE", "INVITED", "DEACTIVATED"];

/** Role and team. A team is needed when the role works with the records of a team. */
function RoleFields(props: {
  role: Role;
  teamId: string | null;
  teamError?: string;
  roleLocked?: boolean;
  onRole: (role: Role) => void;
  onTeam: (teamId: string | null) => void;
}) {
  const { t } = useTranslation();
  const { me, teams, roles } = useStore();
  const role = roles.find((r) => r.id === props.role)!;
  const isFree = !needsTeam(role);
  return (
    <>
      <Select
        label={t("settings.role")}
        description={props.roleLocked ? t("members.lastAdmin") : t(`home.scope.${role.scope}`)}
        disabled={props.roleLocked}
        allowDeselect={false}
        value={props.role}
        onChange={(value) => value && props.onRole(value as Role)}
        // Only an admin can make somebody else an admin.
        data={roles
          .filter((r) => r.id !== ADMIN || me.role === ADMIN)
          .map((r) => ({ value: r.id, label: r.name }))}
      />
      <Select
        label={t("settings.team")}
        description={isFree ? t("members.teamHint") : undefined}
        required={!isFree}
        clearable={isFree}
        placeholder={isFree ? t("members.noTeam") : undefined}
        value={props.teamId}
        error={props.teamError}
        onChange={props.onTeam}
        data={teams.map((x) => ({ value: x.id, label: x.name }))}
      />
    </>
  );
}

function useTeamNeeded() {
  const { roles } = useStore();
  return (id: Role) => roles.some((r) => r.id === id && needsTeam(r));
}

function InviteModal({ onClose }: { onClose: () => void }) {
  const { t } = useTranslation();
  const rules = useRules();
  const { members, users, roles, inviteMember } = useStore();
  const isTeamNeeded = useTeamNeeded();
  const isTaken = (email: string) => {
    const user = users.find((u) => u.email === email.trim().toLowerCase());
    return members.some((m) => m.userId === user?.id);
  };
  const form = useForm({
    initialValues: {
      name: "",
      email: "",
      role: roles.find((r) => r.id !== ADMIN)?.id ?? ADMIN,
      teamId: null as string | null,
    },
    validate: {
      name: rules.required,
      email: (value) => rules.required(value) ?? (isTaken(value) ? t("members.taken") : null),
      teamId: (value, { role }) => (isTeamNeeded(role) ? rules.required(value) : null),
    },
  });
  return (
    <FormModal
      title={t("members.inviteTitle")}
      okText={t("members.inviteOk")}
      onClose={onClose}
      onSubmit={form.onSubmit((v) => {
        inviteMember({ ...v, teamId: v.teamId ?? undefined });
        toast.success(t("members.invited", { email: v.email.trim() }));
        onClose();
      })}
    >
      <Text size="sm" c="dimmed">
        {t("members.inviteHint")}
      </Text>
      <TextInput label={t("common.name")} required {...form.getInputProps("name")} />
      <TextInput label={t("common.email")} type="email" required {...form.getInputProps("email")} />
      <RoleFields
        role={form.values.role}
        teamId={form.values.teamId}
        teamError={form.errors.teamId as string | undefined}
        onRole={(role) => form.setFieldValue("role", role)}
        onTeam={(teamId) => form.setFieldValue("teamId", teamId)}
      />
    </FormModal>
  );
}

/** Also used to bring back a deactivated member, whose old team may be gone. */
function EditModal({ member, onClose }: { member: Membership; onClose: () => void }) {
  const { t } = useTranslation();
  const rules = useRules();
  const { activeMembers, teams, updateMember } = useStore();
  const isTeamNeeded = useTeamNeeded();
  const name = userName(member.userId);
  const isBack = member.status === "DEACTIVATED";
  const isLastAdmin =
    member.status === "ACTIVE" &&
    member.role === ADMIN &&
    activeMembers.filter((m) => m.role === ADMIN).length === 1;
  const form = useForm({
    initialValues: {
      role: member.role,
      teamId: teams.find((x) => x.id === member.teamId)?.id ?? null,
    },
    validate: { teamId: (value, { role }) => (isTeamNeeded(role) ? rules.required(value) : null) },
  });
  const { role, teamId } = form.values;
  return (
    <FormModal
      title={t("members.editTitle", { name })}
      okText={isBack ? t("members.reactivate") : undefined}
      onClose={onClose}
      onSubmit={form.onSubmit(() => {
        updateMember(member.userId, { role, teamId: teamId ?? undefined });
        toast.success(t(isBack ? "members.reactivated" : "members.saved", { name }));
        onClose();
      })}
    >
      <RoleFields
        role={role}
        teamId={teamId}
        teamError={form.errors.teamId as string | undefined}
        roleLocked={isLastAdmin}
        onRole={(value) => form.setFieldValue("role", value)}
        onTeam={(value) => form.setFieldValue("teamId", value)}
      />
      {member.status === "ACTIVE" && teamId && teamId !== member.teamId && (
        <Alert color="blue">{t("members.moves", { name })}</Alert>
      )}
    </FormModal>
  );
}

function DeactivateModal({ member, onClose }: { member: Membership; onClose: () => void }) {
  const { t } = useTranslation();
  const rules = useRules();
  const { activeMembers, roleOf, workOf, deactivateMember } = useStore();
  const name = userName(member.userId);
  const { hasAny, ...work } = workOf(member.userId);
  const form = useForm({
    initialValues: { ownerId: null as string | null },
    validate: { ownerId: (value) => (hasAny ? rules.required(value) : null) },
  });
  return (
    <FormModal
      danger
      title={t("members.deactivateTitle", { name })}
      okText={t("members.deactivate")}
      onClose={onClose}
      onSubmit={form.onSubmit(({ ownerId }) => {
        deactivateMember(member.userId, ownerId ?? undefined);
        toast.success(t("members.deactivated", { name }));
        onClose();
      })}
    >
      <Text size="sm">{t("members.deactivateText", { name })}</Text>
      {hasAny && (
        <>
          <Alert color="orange">{t("members.owns", work)}</Alert>
          <Select
            label={t("members.newOwner")}
            description={t("members.newOwnerHint")}
            required
            data={activeMembers
              .filter((m) => m.userId !== member.userId)
              .map((m) => ({
                value: m.userId,
                label: `${userName(m.userId)}, ${roleOf(m).name}`,
              }))}
            {...form.getInputProps("ownerId")}
          />
        </>
      )}
    </FormModal>
  );
}

type Dialog = { kind: "invite" } | { kind: "edit" | "deactivate"; member: Membership };

export function MembersPanel() {
  const { t } = useTranslation();
  const time = useTime();
  const { me, members, teams, users, roleOf, workOf, resendInvite, cancelInvite } = useStore();
  /** Who is not an admin cannot change an admin, or their own role. */
  const canManage = (m: Membership) =>
    me.role === ADMIN || (m.role !== ADMIN && m.userId !== me.userId);
  const [dialog, setDialog] = useState<Dialog>();
  const close = () => setDialog(undefined);
  const rows = [...members].sort(
    (a, b) =>
      ORDER.indexOf(a.status) - ORDER.indexOf(b.status) ||
      userName(a.userId).localeCompare(userName(b.userId)),
  );
  const emailOf = (userId: string) => users.find((u) => u.id === userId)?.email ?? "";

  const menuOf = (m: Membership) => (
    <>
      <Menu.Item onClick={() => setDialog({ kind: "edit", member: m })}>
        {t(m.status === "DEACTIVATED" ? "members.reactivate" : "members.edit")}
      </Menu.Item>
      {m.status === "INVITED" && (
        <>
          <Menu.Item
            onClick={() => {
              resendInvite(m.userId);
              toast.success(t("members.invited", { email: emailOf(m.userId) }));
            }}
          >
            {t("members.resend")}
          </Menu.Item>
          <Menu.Item
            color="red"
            onClick={() => {
              cancelInvite(m.userId);
              toast.success(t("members.inviteCancelled"));
            }}
          >
            {t("members.cancelInvite")}
          </Menu.Item>
        </>
      )}
      {m.status === "ACTIVE" && m.userId !== me.userId && (
        <Menu.Item color="red" onClick={() => setDialog({ kind: "deactivate", member: m })}>
          {t("members.deactivate")}
        </Menu.Item>
      )}
    </>
  );

  return (
    <Panel
      title={t("settings.members")}
      count={members.filter((m) => m.status === "ACTIVE").length}
      extra={
        <Button
          size="xs"
          leftSection={<Plus size={14} />}
          onClick={() => setDialog({ kind: "invite" })}
        >
          {t("members.invite")}
        </Button>
      }
    >
      <Table verticalSpacing="sm" highlightOnHover>
        <Table.Thead>
          <Table.Tr>
            <Table.Th>{t("common.name")}</Table.Th>
            <Table.Th>{t("settings.role")}</Table.Th>
            <Table.Th>{t("settings.team")}</Table.Th>
            <Table.Th>{t("members.openWork")}</Table.Th>
            <Table.Th>{t("members.lastActive")}</Table.Th>
            <Table.Th>{t("common.status")}</Table.Th>
            <Table.Th w={48} />
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody>
          {rows.map((m) => {
            const name = userName(m.userId);
            const { leads, projects } = workOf(m.userId);
            return (
              <Table.Tr key={m.userId} opacity={m.status === "DEACTIVATED" ? 0.65 : undefined}>
                <Table.Td>
                  <Person
                    name={m.userId === me.userId ? `${name} (${t("members.you")})` : name}
                    sub={emailOf(m.userId)}
                    size={36}
                  />
                </Table.Td>
                <Table.Td>{roleOf(m).name}</Table.Td>
                <Table.Td>
                  {teams.find((x) => x.id === m.teamId)?.name ?? (
                    <Muted>{t("members.noTeam")}</Muted>
                  )}
                </Table.Td>
                <Table.Td>
                  {m.status === "ACTIVE" && t("members.work", { leads, projects })}
                </Table.Td>
                <Table.Td>
                  {m.status === "INVITED" && m.invitedAt
                    ? t("members.invitedOn", { date: time.date(m.invitedAt) })
                    : m.lastActiveAt && time.date(m.lastActiveAt)}
                </Table.Td>
                <Table.Td>
                  <Badge color={STATUS_COLOR[m.status]}>{t(`members.status.${m.status}`)}</Badge>
                </Table.Td>
                <Table.Td>
                  <Menu position="bottom-end" disabled={!canManage(m)}>
                    <Menu.Target>
                      <ActionIcon
                        disabled={!canManage(m)}
                        variant="subtle"
                        color="gray"
                        aria-label={t("members.actions", { name })}
                      >
                        <Ellipsis size={18} />
                      </ActionIcon>
                    </Menu.Target>
                    <Menu.Dropdown>{menuOf(m)}</Menu.Dropdown>
                  </Menu>
                </Table.Td>
              </Table.Tr>
            );
          })}
        </Table.Tbody>
      </Table>
      {dialog?.kind === "invite" && <InviteModal onClose={close} />}
      {dialog?.kind === "edit" && <EditModal member={dialog.member} onClose={close} />}
      {dialog?.kind === "deactivate" && <DeactivateModal member={dialog.member} onClose={close} />}
    </Panel>
  );
}

function TeamModal({ team, onClose }: { team?: Team; onClose: () => void }) {
  const { t } = useTranslation();
  const rules = useRules();
  const { teams, saveTeam } = useStore();
  const isTaken = (name: string) =>
    teams.some((x) => x.id !== team?.id && x.name.toLowerCase() === name.trim().toLowerCase());
  const form = useForm({
    initialValues: { name: team?.name ?? "" },
    validate: {
      name: (value) => rules.required(value) ?? (isTaken(value) ? t("members.teamTaken") : null),
    },
  });
  return (
    <FormModal
      title={t(team ? "members.renameTeam" : "members.addTeam")}
      onClose={onClose}
      onSubmit={form.onSubmit(({ name }) => {
        saveTeam(team?.id, name.trim());
        toast.success(t("members.teamSaved"));
        onClose();
      })}
    >
      <TextInput
        label={t("members.teamName")}
        required
        maxLength={40}
        {...form.getInputProps("name")}
      />
    </FormModal>
  );
}

export function TeamsPanel() {
  const { t } = useTranslation();
  const { teams, members, roles, roleOf, deleteTeam } = useStore();
  const rank = (m: Membership) => roles.findIndex((r) => r.id === m.role);
  const [dialog, setDialog] = useState<{ team?: Team }>();

  const confirmDelete = (team: Team) =>
    modals.openConfirmModal({
      title: t("members.deleteTeam", { name: team.name }),
      labels: { confirm: t("common.delete"), cancel: t("common.cancel") },
      confirmProps: { color: "red" },
      onConfirm: () => {
        deleteTeam(team.id);
        toast.success(t("members.teamDeleted"));
      },
    });

  return (
    <Panel
      title={t("members.teams")}
      count={teams.length}
      extra={
        <Button size="xs" leftSection={<Plus size={14} />} onClick={() => setDialog({})}>
          {t("members.addTeam")}
        </Button>
      }
    >
      <Text size="sm" c="dimmed" mb="lg">
        {t("members.teamsIntro")}
      </Text>
      {teams.length === 0 && <Muted>{t("members.teamsEmpty")}</Muted>}
      <ul className="rows">
        {teams.map((team) => {
          const people = members
            .filter((m) => m.teamId === team.id && m.status !== "DEACTIVATED")
            .sort((a, b) => rank(a) - rank(b));
          const hasManager = people.some(
            (m) => roleOf(m).scope === "TEAM" && m.status === "ACTIVE",
          );
          return (
            <li key={team.id}>
              <div className="row-line">
                <Group gap="xs">
                  <strong>{team.name}</strong>
                  <Muted>{t("members.people", { count: people.length })}</Muted>
                  {!hasManager && <Badge color="orange">{t("members.noManager")}</Badge>}
                </Group>
                <Group gap={4}>
                  <ActionIcon
                    variant="subtle"
                    color="gray"
                    aria-label={t("members.renameTeam")}
                    onClick={() => setDialog({ team })}
                  >
                    <Pencil size={16} />
                  </ActionIcon>
                  <ActionIcon
                    variant="subtle"
                    color="red"
                    aria-label={t("common.delete")}
                    onClick={() =>
                      people.length > 0
                        ? toast.warning(t("members.teamInUse"))
                        : confirmDelete(team)
                    }
                  >
                    <Trash2 size={16} />
                  </ActionIcon>
                </Group>
              </div>
              <Group gap="xl" mt="sm">
                {people.length === 0 && <Muted>{t("members.teamEmpty")}</Muted>}
                {people.map((m) => (
                  <Person
                    key={m.userId}
                    name={userName(m.userId)}
                    sub={[
                      roleOf(m).name,
                      m.status === "INVITED" && t("members.status.INVITED"),
                    ]
                      .filter(Boolean)
                      .join(", ")}
                    size={32}
                  />
                ))}
              </Group>
            </li>
          );
        })}
      </ul>
      {dialog && <TeamModal team={dialog.team} onClose={() => setDialog(undefined)} />}
    </Panel>
  );
}

/** A new role starts as a copy, so only the differences need a change. */
function RoleModal({ role, onClose }: { role?: RoleRules; onClose: () => void }) {
  const { t } = useTranslation();
  const rules = useRules();
  const { roles, saveRole } = useStore();
  const isTaken = (name: string) =>
    roles.some((r) => r.id !== role?.id && r.name.toLowerCase() === name.trim().toLowerCase());
  const form = useForm({
    initialValues: { name: role?.name ?? "", from: role?.id ?? roles[0]!.id },
    validate: {
      name: (value) => rules.required(value) ?? (isTaken(value) ? t("members.roleTaken") : null),
    },
  });
  return (
    <FormModal
      title={t(role ? "members.renameRole" : "members.addRole")}
      onClose={onClose}
      onSubmit={form.onSubmit(({ name, from }) => {
        const base = roles.find((r) => r.id === from)!;
        saveRole({ ...base, id: role?.id ?? "", name: name.trim() });
        toast.success(t("members.roleSaved"));
        onClose();
      })}
    >
      <TextInput
        label={t("members.roleName")}
        required
        maxLength={30}
        {...form.getInputProps("name")}
      />
      {!role && (
        <Select
          label={t("members.copyFrom")}
          allowDeselect={false}
          data={roles.map((r) => ({ value: r.id, label: r.name }))}
          {...form.getInputProps("from")}
        />
      )}
    </FormModal>
  );
}

/** Every change is saved at once, and works at once for everybody with the role. */
export function RolesPanel() {
  const { t } = useTranslation();
  const { roles, members, saveRole, deleteRole } = useStore();
  const [dialog, setDialog] = useState<{ role?: RoleRules }>();
  const countOf = (role: RoleRules) => members.filter((m) => m.role === role.id).length;
  const save = (role: RoleRules, values: Partial<RoleRules>) => {
    saveRole({ ...role, ...values });
    toast.success(t("members.roleSaved"), "role-saved");
  };

  const confirmDelete = (role: RoleRules) =>
    modals.openConfirmModal({
      title: t("members.deleteRole", { name: role.name }),
      labels: { confirm: t("common.delete"), cancel: t("common.cancel") },
      confirmProps: { color: "red" },
      onConfirm: () => {
        deleteRole(role.id);
        toast.success(t("members.roleDeleted"));
      },
    });

  const reach = (key: "scope" | "create" | "handOver", options: readonly string[]) => (
    <Table.Tr key={key}>
      <Table.Td>{t(`members.can.${key}`)}</Table.Td>
      {roles.map((role) => (
        <Table.Td key={role.id}>
          <Select
            size="xs"
            aria-label={`${role.name}: ${t(`members.can.${key}`)}`}
            allowDeselect={false}
            disabled={role.id === ADMIN}
            value={role[key] as string}
            onChange={(value) => value && save(role, { [key]: value })}
            data={options.map((value) => ({
              value,
              label: t(`members.reach.${key}.${value}` as "members.reach.scope.OWN"),
            }))}
          />
        </Table.Td>
      ))}
    </Table.Tr>
  );

  return (
    <Panel
      title={t("members.roles")}
      count={roles.length}
      extra={
        <Button size="xs" leftSection={<Plus size={14} />} onClick={() => setDialog({})}>
          {t("members.addRole")}
        </Button>
      }
    >
      <Text size="sm" c="dimmed" mb="md">
        {t("members.rolesIntro")}
      </Text>
      <Table.ScrollContainer minWidth={280 + roles.length * 170}>
        <Table verticalSpacing="sm" highlightOnHover>
          <Table.Thead>
            <Table.Tr>
              <Table.Th>{t("members.permission")}</Table.Th>
              {roles.map((role) => (
                <Table.Th key={role.id}>
                  <Group gap={4} wrap="nowrap" justify="space-between">
                    <div>
                      {role.name}
                      <Text size="xs" c="dimmed">
                        {t("members.people", { count: countOf(role) })}
                      </Text>
                    </div>
                    {role.id !== ADMIN && (
                      <Menu position="bottom-end">
                        <Menu.Target>
                          <ActionIcon
                            variant="subtle"
                            color="gray"
                            aria-label={t("members.actions", { name: role.name })}
                          >
                            <Ellipsis size={16} />
                          </ActionIcon>
                        </Menu.Target>
                        <Menu.Dropdown>
                          <Menu.Item onClick={() => setDialog({ role })}>
                            {t("members.renameRole")}
                          </Menu.Item>
                          <Menu.Item
                            color="red"
                            onClick={() =>
                              countOf(role) > 0
                                ? toast.warning(t("members.roleInUse"))
                                : confirmDelete(role)
                            }
                          >
                            {t("common.delete")}
                          </Menu.Item>
                        </Menu.Dropdown>
                      </Menu>
                    )}
                  </Group>
                </Table.Th>
              ))}
            </Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {reach("scope", SCOPES)}
            {reach("create", SCOPES)}
            {reach("handOver", HAND_OVER)}
            {SWITCHES.map((key) => (
              <Table.Tr key={key}>
                <Table.Td>{t(`members.can.${key}`)}</Table.Td>
                {roles.map((role) => (
                  <Table.Td key={role.id}>
                    <Checkbox
                      aria-label={`${role.name}: ${t(`members.can.${key}`)}`}
                      disabled={role.id === ADMIN}
                      checked={role[key]}
                      onChange={(e) => save(role, { [key]: e.currentTarget.checked })}
                    />
                  </Table.Td>
                ))}
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      </Table.ScrollContainer>
      {dialog && <RoleModal role={dialog.role} onClose={() => setDialog(undefined)} />}
    </Panel>
  );
}
