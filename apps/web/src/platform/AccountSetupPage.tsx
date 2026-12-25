import { Alert, Button, Center, Paper, PasswordInput, Stack, Text, Title } from "@mantine/core";
import { useForm } from "@mantine/form";
import { notifications } from "@mantine/notifications";
import { useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, useNavigate } from "react-router";
import { useSetUpAccount } from "../api/generated/endpoints/auth-controller/auth-controller";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import { apiErrorKey } from "../api/http";
import { BrandHeader } from "../shared/ui/BrandHeader";
import { MIN_PASSWORD_LENGTH, passwordFits, readSetupToken } from "./setupLink";

/**
 * Where a new business admin chooses their first password with the one-time link (docs/adr/0017). The token
 * comes from the hash, which is cleared from the address bar at once, and goes to the server in the body.
 */
export function AccountSetupPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  // Also fetches the CSRF cookie the request needs
  const session = useGetSession();
  const [token] = useState(() => readSetupToken(window.location.hash));
  useEffect(() => {
    // Off the address bar and the browser history once read
    window.history.replaceState(null, "", window.location.pathname);
  }, []);
  const setUp = useSetUpAccount({
    mutation: {
      onSuccess: () => {
        notifications.show({ message: t("accountSetup.done") });
        void navigate("/sign-in", { replace: true });
      },
    },
  });
  const form = useForm({
    mode: "uncontrolled",
    initialValues: { password: "", confirm: "" },
    validate: {
      password: (value) =>
        passwordFits(value) ? null : t("accountSetup.tooShort", { count: MIN_PASSWORD_LENGTH }),
      confirm: (value, values) => (value !== values.password ? t("accountSetup.mismatch") : null),
    },
  });

  return (
    <Center mih="100vh" p="md" className="crm-auth-bg" style={{ flexDirection: "column" }}>
      <BrandHeader />
      <Paper withBorder shadow="md" p="xl" w="100%" maw={400}>
        {token === undefined ? (
          <Stack>
            <Title order={2}>{t("accountSetup.title")}</Title>
            <Alert color="yellow" role="alert">
              {t("accountSetup.noLink")}
            </Alert>
            <Button component={Link} to="/sign-in" variant="default">
              {t("accountSetup.toSignIn")}
            </Button>
          </Stack>
        ) : (
          <form
            noValidate
            onSubmit={form.onSubmit((values) => {
              setUp.mutate({ data: { token, password: values.password } });
            })}
          >
            <Stack>
              <Title order={2}>{t("accountSetup.title")}</Title>
              <Text c="dimmed" size="sm">
                {t("accountSetup.intro", { count: MIN_PASSWORD_LENGTH })}
              </Text>
              {setUp.isError && (
                <Alert color="red" role="alert">
                  {t(apiErrorKey(setUp.error))}
                </Alert>
              )}
              <PasswordInput
                label={t("accountSetup.password")}
                autoComplete="new-password"
                withAsterisk
                key={form.key("password")}
                {...form.getInputProps("password")}
              />
              <PasswordInput
                label={t("accountSetup.confirm")}
                autoComplete="new-password"
                withAsterisk
                key={form.key("confirm")}
                {...form.getInputProps("confirm")}
              />
              <Button type="submit" loading={setUp.isPending} disabled={session.isPending}>
                {t("accountSetup.submit")}
              </Button>
            </Stack>
          </form>
        )}
      </Paper>
    </Center>
  );
}
