import { Menu } from "@mantine/core";
import { useTranslation } from "react-i18next";
import { accountRequestLink } from "../shared/contact/accountRequest";
import { useIsDemo } from "../shared/permissions/useMay";

/** In the demo business, every visitor can ask for an account of their own (docs/adr/0024). */
export function OwnAccountMenuItem() {
  const { t } = useTranslation();
  const demo = useIsDemo();
  if (!demo) {
    return null;
  }
  return (
    <Menu.Item component="a" href={accountRequestLink(t("contact.accountSubject"))}>
      {t("demo.ownAccount")}
    </Menu.Item>
  );
}
