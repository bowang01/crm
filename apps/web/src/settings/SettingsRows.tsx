import { ActionIcon, Badge, Menu, Pagination, Text } from "@mantine/core";
import { modals } from "@mantine/modals";
import { Ellipsis } from "lucide-react";
import { useTranslation } from "react-i18next";

/** Shown or hidden in the lists people choose from. */
export function ActiveBadge({ active }: { active: boolean }) {
  const { t } = useTranslation();
  return (
    <Badge color={active ? "teal" : "gray"}>
      {t(active ? "settings.active" : "settings.hidden")}
    </Badge>
  );
}

/** How many records use a row; settings managers always get the count. */
export function UsedBy({ count }: { count: number | undefined }) {
  const { t } = useTranslation();
  return <Text size="sm">{t("settings.records", { count: count ?? 0 })}</Text>;
}

/** Edit, hide or show, and delete after a confirmation. A row in use cannot be deleted, only hidden. */
export function RowMenu(props: {
  name: string;
  active: boolean;
  /** Unknown counts as in use: the server refuses the delete anyway. */
  inUse: boolean | undefined;
  onEdit: () => void;
  onToggle: () => void;
  onDelete: () => void;
}) {
  const { t } = useTranslation();
  return (
    <Menu position="bottom-end">
      <Menu.Target>
        <ActionIcon
          variant="subtle"
          color="gray"
          aria-label={t("common.actions", { name: props.name })}
        >
          <Ellipsis size={18} />
        </ActionIcon>
      </Menu.Target>
      <Menu.Dropdown>
        <Menu.Item onClick={props.onEdit}>{t("common.edit")}</Menu.Item>
        <Menu.Item onClick={props.onToggle}>
          {t(props.active ? "settings.hide" : "settings.show")}
        </Menu.Item>
        <Menu.Item
          color="red"
          disabled={props.inUse !== false}
          onClick={() => {
            modals.openConfirmModal({
              title: t("common.deleteTitle", { name: props.name }),
              children: <Text size="sm">{t("common.deleteText")}</Text>,
              labels: { confirm: t("common.delete"), cancel: t("common.cancel") },
              confirmProps: { color: "red" },
              onConfirm: props.onDelete,
            });
          }}
        >
          {t("common.delete")}
        </Menu.Item>
      </Menu.Dropdown>
    </Menu>
  );
}

/** Settings lists load 100 rows a page; more pages are rare. */
export const SETTINGS_PAGE_SIZE = 100;

export function SettingsPagination(props: {
  page: number;
  total: number;
  onChange: (page: number) => void;
}) {
  const pages = Math.ceil(props.total / SETTINGS_PAGE_SIZE);
  return pages > 1 ? (
    <Pagination mt="md" value={props.page} total={pages} onChange={props.onChange} />
  ) : null;
}
