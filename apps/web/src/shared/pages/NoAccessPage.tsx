import { Button, Stack, Text, Title } from "@mantine/core";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";

/** Shown instead of a page the role does not open. */
export function NoAccessPage() {
  const { t } = useTranslation();

  return (
    <Stack align="flex-start">
      <Title order={2}>{t("noAccess.title")}</Title>
      <Text>{t("noAccess.text")}</Text>
      <Button component={Link} to="/">
        {t("notFound.back")}
      </Button>
    </Stack>
  );
}
