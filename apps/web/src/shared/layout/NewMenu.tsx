import { ActionIcon, Button, Menu, useMantineTheme } from "@mantine/core";
import { Hammer, Handshake, Plus, Users } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router";
import { CustomerModal } from "../../customers/CustomerModal";
import { useShowCustomer } from "../../customers/useShowCustomer";
import { useIsMobile } from "../responsive";

/** "New" in the top bar: adds a record from any page. Later sprints add tasks and meetings. */
export function NewMenu() {
  const { t } = useTranslation();
  const showCustomer = useShowCustomer();
  const navigate = useNavigate();
  const isMobile = useIsMobile();
  // Icon buttons default to grey in the theme; the New button keeps the primary colour
  const { primaryColor } = useMantineTheme();
  const [adding, setAdding] = useState(false);

  return (
    <>
      <Menu position="bottom-end" width={200}>
        <Menu.Target>
          {isMobile ? (
            <ActionIcon
              variant="filled"
              color={primaryColor}
              size="lg"
              aria-label={t("create.menu")}
            >
              <Plus size={18} />
            </ActionIcon>
          ) : (
            <Button leftSection={<Plus size={16} />}>{t("create.menu")}</Button>
          )}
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
