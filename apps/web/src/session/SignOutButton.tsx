import { Button } from "@mantine/core";
import { LogOut } from "lucide-react";
import { useTranslation } from "react-i18next";
import { useSignOut } from "./useSignOut";

export function SignOutButton() {
  const { t } = useTranslation();
  const { signOut, isPending } = useSignOut();
  return (
    <Button
      variant="subtle"
      color="gray"
      leftSection={<LogOut size={16} />}
      loading={isPending}
      onClick={signOut}
    >
      {t("nav.signOut")}
    </Button>
  );
}
