import { Button, Menu } from "@mantine/core";
import { Plus, Users } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { CustomerModal } from "../../customers/CustomerModal";
import { useShowCustomer } from "../../customers/useShowCustomer";

/** "New" in the top bar: adds a record from any page. Later sprints add leads, tasks and meetings. */
export function NewMenu() {
  const { t } = useTranslation();
  const showCustomer = useShowCustomer();
  const [adding, setAdding] = useState(false);

  return (
    <>
      <Menu position="bottom-end" width={200}>
        <Menu.Target>
          <Button leftSection={<Plus size={16} />}>{t("create.menu")}</Button>
        </Menu.Target>
        <Menu.Dropdown>
          <Menu.Item
            leftSection={<Users size={14} />}
            onClick={() => {
              setAdding(true);
            }}
          >
            {t("create.customer")}
          </Menu.Item>
        </Menu.Dropdown>
      </Menu>
      {adding && (
        <CustomerModal
          onClose={() => {
            setAdding(false);
          }}
          onCreated={(created) => {
            showCustomer(created);
          }}
        />
      )}
    </>
  );
}
