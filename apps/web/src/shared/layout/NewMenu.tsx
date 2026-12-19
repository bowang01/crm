import { Button, Menu } from "@mantine/core";
import { Hammer, Handshake, Plus, Users } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router";
import { CustomerModal } from "../../customers/CustomerModal";
import { useShowCustomer } from "../../customers/useShowCustomer";

/** "New" in the top bar: adds a record from any page. Later sprints add tasks and meetings. */
export function NewMenu() {
  const { t } = useTranslation();
  const showCustomer = useShowCustomer();
  const navigate = useNavigate();
  const [adding, setAdding] = useState(false);

  return (
    <>
      <Menu position="bottom-end" width={200}>
        <Menu.Target>
          <Button leftSection={<Plus size={16} />}>{t("create.menu")}</Button>
        </Menu.Target>
        <Menu.Dropdown>
          <Menu.Item
            leftSection={<Handshake size={14} />}
            onClick={() => {
              void navigate("/leads/new");
            }}
          >
            {t("create.lead")}
          </Menu.Item>
          <Menu.Item
            leftSection={<Hammer size={14} />}
            onClick={() => {
              void navigate("/projects?new=1");
            }}
          >
            {t("create.project")}
          </Menu.Item>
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
