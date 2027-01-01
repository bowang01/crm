import { Menu, Text } from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router";
import { useResetDemo } from "../api/generated/endpoints/demo-controller/demo-controller";
import { apiErrorKey } from "../api/http";
import { useIsAdmin, useIsDemo } from "../shared/permissions/useMay";

/**
 * In the demo business, its Admin can make all its data again at once, as the nightly reset does (docs/adr/0024).
 * Every record may change, so the app loads everything again from the home page.
 */
export function ResetDemoMenuItem() {
  const { t } = useTranslation();
  const demo = useIsDemo();
  const admin = useIsAdmin();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const reset = useResetDemo({
    mutation: {
      onSuccess: () => {
        void navigate("/", { replace: true });
        void queryClient.invalidateQueries();
        notifications.show({ color: "green", message: t("demo.resetDone") });
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  if (!demo || !admin) {
    return null;
  }
  return (
    <Menu.Item
      disabled={reset.isPending}
      onClick={() => {
        modals.openConfirmModal({
          title: t("demo.resetTitle"),
          children: <Text size="sm">{t("demo.resetText")}</Text>,
          labels: { confirm: t("demo.reset"), cancel: t("common.cancel") },
          confirmProps: { color: "red" },
          onConfirm: () => {
            reset.mutate();
          },
        });
      }}
    >
      {t("demo.reset")}
    </Menu.Item>
  );
}
