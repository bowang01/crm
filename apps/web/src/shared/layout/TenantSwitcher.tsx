import { Button, Menu, Text, Tooltip } from "@mantine/core";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { Building2, Check, ChevronsUpDown } from "lucide-react";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router";
import {
  useGetSession,
  useSwitchTenant,
} from "../../api/generated/endpoints/session-controller/session-controller";
import { apiErrorKey } from "../../api/http";
import { startNewSession } from "../../session/sessionCache";

/** The current business at the top of the side menu; opens the list to switch to another one. */
export function TenantSwitcher({ folded }: { folded: boolean }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const session = useGetSession();
  const switchTenant = useSwitchTenant({
    mutation: {
      onSuccess: (entered) => {
        startNewSession(queryClient, entered);
        notifications.show({
          color: "green",
          message: t("nav.switched", { name: entered.currentTenant?.name ?? "" }),
        });
        void navigate("/");
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });

  const current = session.data?.currentTenant;
  const tenants = session.data?.tenants ?? [];
  if (current === undefined) {
    return null;
  }

  const target = folded ? (
    <Tooltip label={current.name} position="right">
      <Button variant="subtle" color="gray" px={8} aria-label={t("nav.switchBusiness")}>
        <Building2 size={18} />
      </Button>
    </Tooltip>
  ) : (
    <Button
      variant="subtle"
      color="gray"
      fullWidth
      justify="space-between"
      leftSection={<Building2 size={18} />}
      rightSection={<ChevronsUpDown size={14} />}
      aria-label={t("nav.switchBusiness")}
    >
      <Text inherit truncate fw={600}>
        {current.name}
      </Text>
    </Button>
  );

  return (
    <Menu width={240} position="bottom-start">
      <Menu.Target>{target}</Menu.Target>
      <Menu.Dropdown>
        <Menu.Label>{t("nav.switchBusiness")}</Menu.Label>
        {tenants.map((tenant) => (
          <Menu.Item
            key={tenant.id}
            rightSection={tenant.id === current.id ? <Check size={14} /> : undefined}
            disabled={switchTenant.isPending}
            onClick={() => {
              if (tenant.id !== current.id) {
                switchTenant.mutate({ data: { tenantId: tenant.id } });
              }
            }}
          >
            {tenant.name}
          </Menu.Item>
        ))}
      </Menu.Dropdown>
    </Menu>
  );
}
