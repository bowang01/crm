import { Group, Text } from "@mantine/core";
import { useTranslation } from "react-i18next";

/** The product mark and name above the sign-in and choose-business cards. */
export function BrandHeader() {
  const { t } = useTranslation();
  return (
    <Group gap={10} justify="center" mb="lg">
      <div className="crm-brand-mark" aria-hidden>
        {t("app.mark")}
      </div>
      <Text fw={600} fz={18} style={{ letterSpacing: "-0.01em" }}>
        {t("app.name")}
      </Text>
    </Group>
  );
}
