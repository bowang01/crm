import { Alert, Button, Center, Paper, PasswordInput, Stack, Text, Title } from "@mantine/core";
import { useForm } from "@mantine/form";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, useNavigate } from "react-router";
import { useResetPassword } from "../api/generated/endpoints/auth-controller/auth-controller";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import { apiErrorKey } from "../api/http";
import { MIN_PASSWORD_LENGTH, passwordFits, readSetupToken } from "../platform/setupLink";
import { BrandHeader } from "../shared/ui/BrandHeader";
import { FORGOT_PASSWORD_PATH } from "./ForgotPasswordPage";

export const RESET_PASSWORD_PATH = "/reset-password";

/**
 * Where a new password is chosen with the link from the reset email (docs/adr/0023). The token comes from the hash,
 * which is cleared from the address bar at once, and goes to the server in the body.
 */
export function ResetPasswordPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  // Also fetches the CSRF cookie the request needs
  const session = useGetSession();
  const [token] = useState(() => readSetupToken(window.location.hash));
  useEffect(() => {
    window.history.replaceState(null, "", window.location.pathname);
  }, []);
  const reset = useResetPassword({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("passwordReset.done") });
        // Every session ended, this one too: nothing cached of it stays
        queryClient.clear();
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
            <Title order={2}>{t("passwordReset.newTitle")}</Title>
            <Alert color="yellow" role="alert">
              {t("passwordReset.noLink")}
            </Alert>
            <Button component={Link} to={FORGOT_PASSWORD_PATH} variant="default">
              {t("passwordReset.askAgain")}
            </Button>
          </Stack>
        ) : (
          <form
            noValidate
            onSubmit={form.onSubmit((values) => {
              reset.mutate({ data: { token, password: values.password } });
            })}
          >
            <Stack>
              <Title order={2}>{t("passwordReset.newTitle")}</Title>
              <Text c="dimmed" size="sm">
                {t("passwordReset.newIntro", { count: MIN_PASSWORD_LENGTH })}
              </Text>
              {reset.isError && (
                <Alert color="red" role="alert">
                  <Stack gap="xs">
                    {t(apiErrorKey(reset.error))}
                    <Button
                      size="xs"
                      variant="default"
                      onClick={() => void navigate(FORGOT_PASSWORD_PATH)}
                    >
                      {t("passwordReset.askAgain")}
                    </Button>
                  </Stack>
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
              <Button type="submit" loading={reset.isPending} disabled={session.isPending}>
                {t("passwordReset.newSubmit")}
              </Button>
            </Stack>
          </form>
        )}
      </Paper>
    </Center>
  );
}
