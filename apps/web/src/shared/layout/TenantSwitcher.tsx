import { Box, Menu, Text, Tooltip, UnstyledButton } from "@mantine/core";
import clsx from "clsx";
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
import classes from "./AppLayout.module.css";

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

  const button = (
    <UnstyledButton
      className={clsx(classes.tenant, folded && classes.tenantFolded)}
      aria-label={t("nav.switchBusiness")}
    >
      <span className={classes.tenantIcon}>
        <Building2 size={16} strokeWidth={1.75} />
      </span>
      {!folded && (
        <>
          <Box style={{ flex: 1, minWidth: 0 }}>
            <Text truncate className={classes.tenantName}>
              {current.name}
            </Text>
            <Text truncate className={classes.tenantRole}>
              {current.role.name}
            </Text>
          </Box>
          <ChevronsUpDown size={14} className={classes.tenantRole} />
        </>
      )}
    </UnstyledButton>
  );
  const target = folded ? (
    <Tooltip label={current.name} position="right">
      {button}
    </Tooltip>
  ) : (
    button
  );

  return (
    <Menu width={240} position="top-start">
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
