import {
  ActionIcon,
  Alert,
  Button,
  Checkbox,
  Group,
  Loader,
  Menu,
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
import { Ellipsis, Plus } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  getListRolesQueryKey,
  useCreateRole,
  useDeleteRole,
  useListRoles,
  useUpdateRole,
} from "../api/generated/endpoints/role-controller/role-controller";
import type { RoleResponse, UpdateRoleRequest } from "../api/generated/model";
import { ApiError, apiErrorKey } from "../api/http";
import { PERMISSIONS, roleUpdate, withPermission } from "./roleRules";

/** At most this many roles; the server pages the list, a business has a handful. */
const ROLE_PAGE_SIZE = 100;

const REACH = {
  scope: ["OWN", "TEAM", "ALL"],
  createScope: ["OWN", "TEAM", "ALL"],
  handOverScope: ["NONE", "TEAM", "ALL"],
} as const;

/** One column per role, one row per scope and feature block. Every change is saved at once. Admins only. */
export function RoleSettings() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [dialog, setDialog] = useState<{ role?: RoleResponse }>();
  const roles = useListRoles({ pageSize: ROLE_PAGE_SIZE });
  const refresh = () => queryClient.invalidateQueries({ queryKey: getListRolesQueryKey() });
  /** The saved role at once, with its new version, so the next click does not send the old one. */
  const keep = (saved: RoleResponse) => {
    queryClient.setQueryData<typeof roles.data>(
      getListRolesQueryKey({ pageSize: ROLE_PAGE_SIZE }),
      (page) =>
        page && {
          ...page,
          items: page.items.map((role) => (role.id === saved.id ? { ...role, ...saved } : role)),
        },
    );
  };
  const failed = (error: unknown) => {
    notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    // A conflict or a refusal leaves the matrix as the server has it
    void refresh();
  };
  const update = useUpdateRole({
    mutation: {
      onSuccess: (saved) => {
        notifications.show({ id: "role-saved", color: "green", message: t("common.saved") });
        keep(saved);
        void refresh();
      },
      onError: failed,
    },
  });
  const remove = useDeleteRole({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("common.deleted") });
        void refresh();
      },
      onError: failed,
    },
  });
  const save = (role: RoleResponse, change: Partial<UpdateRoleRequest>) => {
    update.mutate({ id: role.id, data: roleUpdate(role, change) });
  };
  const askToDelete = (role: RoleResponse) => {
    if (role.memberCount > 0) {
      notifications.show({ color: "yellow", message: t("roles.inUse") });
      return;
    }
    modals.openConfirmModal({
      title: t("roles.deleteTitle", { name: role.name }),
      children: <Text size="sm">{t("roles.deleteText")}</Text>,
      labels: { confirm: t("common.delete"), cancel: t("common.cancel") },
      confirmProps: { color: "red" },
      onConfirm: () => {
        remove.mutate({ id: role.id });
      },
    });
  };

  const header = (
    <>
      <Group justify="space-between">
        <Title order={3}>{t("roles.title")}</Title>
        <Button
          size="xs"
          leftSection={<Plus size={14} />}
          disabled={!roles.data}
          onClick={() => {
            setDialog({});
          }}
        >
          {t("roles.add")}
        </Button>
      </Group>
      <Text size="sm" c="dimmed">
        {t("roles.intro")}
      </Text>
    </>
  );
  if (roles.isPending) {
    return (
      <Stack gap="md">
        {header}
        <Loader size="sm" aria-label={t("common.loading")} />
      </Stack>
    );
  }
  if (roles.isError) {
    return (
      <Stack gap="md">
        {header}
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(roles.error))}
            <Button size="xs" variant="default" onClick={() => void roles.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      </Stack>
    );
  }
  const list = roles.data.items;
  const busy = update.isPending;

  const reachRow = (key: keyof typeof REACH) => (
    <Table.Tr key={key}>
      <Table.Td>{t(`roles.reachLabel.${key}`)}</Table.Td>
      {list.map((role) => (
        <Table.Td key={role.id}>
          <Select
            size="xs"
            aria-label={`${role.name}: ${t(`roles.reachLabel.${key}`)}`}
            allowDeselect={false}
            disabled={role.admin || busy}
            value={role[key]}
            onChange={(value) => {
              if (value !== null && value !== role[key]) save(role, { [key]: value });
            }}
            data={REACH[key].map((value) => ({
              value,
              label: t(`roles.reach.${key}.${value}` as "roles.reach.scope.OWN"),
            }))}
          />
        </Table.Td>
      ))}
    </Table.Tr>
  );

  return (
    <Stack gap="md">
      {header}
      <Table.ScrollContainer minWidth={280 + list.length * 170} type="native">
        <Table verticalSpacing="sm" highlightOnHover>
          <Table.Thead>
            <Table.Tr>
              <Table.Th>{t("roles.permission")}</Table.Th>
              {list.map((role) => (
                <Table.Th key={role.id}>
                  <Group gap={4} wrap="nowrap" justify="space-between">
                    <div>
                      {role.name}
                      <Text size="xs" c="dimmed">
                        {role.admin
                          ? t("roles.adminFixed")
                          : t("roles.people", { count: role.memberCount })}
                      </Text>
                    </div>
                    {!role.admin && (
                      <Menu position="bottom-end">
                        <Menu.Target>
                          <ActionIcon
                            variant="subtle"
                            color="gray"
                            aria-label={t("common.actions", { name: role.name })}
                          >
                            <Ellipsis size={16} />
                          </ActionIcon>
                        </Menu.Target>
                        <Menu.Dropdown>
                          <Menu.Item
                            onClick={() => {
                              setDialog({ role });
                            }}
                          >
                            {t("roles.rename")}
                          </Menu.Item>
                          <Menu.Item
                            color="red"
                            onClick={() => {
                              askToDelete(role);
                            }}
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
            {reachRow("scope")}
            {reachRow("createScope")}
            {reachRow("handOverScope")}
            {PERMISSIONS.map((permission) => (
              <Table.Tr key={permission}>
                <Table.Td>{t(`roles.permissions.${permission}`)}</Table.Td>
                {list.map((role) => (
                  <Table.Td key={role.id}>
                    <Checkbox
                      aria-label={`${role.name}: ${t(`roles.permissions.${permission}`)}`}
                      disabled={role.admin || busy}
                      checked={role.admin || role.permissions.includes(permission)}
                      onChange={(event) => {
                        save(role, {
                          permissions: withPermission(
                            role.permissions,
                            permission,
                            event.currentTarget.checked,
                          ),
                        });
                      }}
                    />
                  </Table.Td>
                ))}
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      </Table.ScrollContainer>
      {dialog && (
        <RoleModal
          role={dialog.role}
          roles={list}
          onClose={() => {
            setDialog(undefined);
          }}
          onSaved={() => void refresh()}
        />
      )}
    </Stack>
  );
}

/** A new role starts as a copy of another, so only the differences need a change; an existing one is renamed. */
function RoleModal(props: {
  role: RoleResponse | undefined;
  roles: RoleResponse[];
  onClose: () => void;
  onSaved: () => void;
}) {
  const { t } = useTranslation();
  const { role, roles } = props;
  const firstOther = roles.find((other) => !other.admin) ?? roles[0];
  const form = useForm({
    initialValues: { name: role?.name ?? "", from: firstOther?.id ?? "" },
    validate: { name: (value) => (value.trim() === "" ? t("common.nameRequired") : null) },
  });
  const done = () => {
    notifications.show({ color: "green", message: t("common.saved") });
    props.onSaved();
    props.onClose();
  };
  const failed = (error: unknown) => {
    if (error instanceof ApiError && error.code === "NAME_TAKEN") {
      form.setFieldError("name", t("roles.taken"));
    } else {
      notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    }
  };
  const create = useCreateRole({ mutation: { onSuccess: done, onError: failed } });
  const update = useUpdateRole({ mutation: { onSuccess: done, onError: failed } });

  return (
    <Modal opened onClose={props.onClose} title={t(role ? "roles.rename" : "roles.add")}>
      <form
        noValidate
        onSubmit={form.onSubmit(({ name, from }) => {
          if (role) {
            // The matrix may have saved this role since the dialog opened: rename the latest version
            const latest = roles.find((other) => other.id === role.id) ?? role;
            update.mutate({ id: role.id, data: roleUpdate(latest, { name: name.trim() }) });
          } else {
            create.mutate({ data: { name: name.trim(), copyFromRoleId: from } });
          }
        })}
      >
        <Stack>
          <TextInput
            label={t("roles.name")}
            required
            maxLength={100}
            data-autofocus
            {...form.getInputProps("name")}
          />
          {!role && (
            <Select
              label={t("roles.copyFrom")}
              allowDeselect={false}
              comboboxProps={{ withinPortal: true }}
              data={roles.map((other) => ({ value: other.id, label: other.name }))}
              {...form.getInputProps("from")}
            />
          )}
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
