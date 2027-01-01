import { Alert, Button, Center, Paper, Stack, Text, TextInput, Title } from "@mantine/core";
import { isEmail, useForm } from "@mantine/form";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";
import { useRequestPasswordReset } from "../api/generated/endpoints/auth-controller/auth-controller";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import { apiErrorKey } from "../api/http";
import { BrandHeader } from "../shared/ui/BrandHeader";

export const FORGOT_PASSWORD_PATH = "/forgot-password";

/**
 * Asks for a password reset link (docs/adr/0023). The answer is the same whether the email has an account or not,
 * so the page only says that a link was sent if there is one.
 */
export function ForgotPasswordPage() {
  const { t } = useTranslation();
  // Also fetches the CSRF cookie the request needs
  const session = useGetSession();
  const request = useRequestPasswordReset();
  const form = useForm({
    mode: "uncontrolled",
    initialValues: { email: "" },
    validate: { email: isEmail(t("signIn.emailInvalid")) },
  });

  return (
    <Center mih="100vh" p="md" className="crm-auth-bg" style={{ flexDirection: "column" }}>
      <BrandHeader />
      <Paper withBorder shadow="md" p="xl" w="100%" maw={400}>
        {request.isSuccess ? (
          <Stack>
            <Title order={2}>{t("passwordReset.title")}</Title>
            <Alert color="teal" role="status">
              {t("passwordReset.sent", { email: request.variables.data.email })}
            </Alert>
            <Button component={Link} to="/sign-in" variant="default">
              {t("passwordReset.toSignIn")}
            </Button>
          </Stack>
        ) : (
          <form
            noValidate
            onSubmit={form.onSubmit((values) => {
              request.mutate({ data: { email: values.email.trim() } });
            })}
          >
            <Stack>
              <Title order={2}>{t("passwordReset.title")}</Title>
              <Text c="dimmed" size="sm">
                {t("passwordReset.intro")}
              </Text>
              {request.isError && (
                <Alert color="red" role="alert">
                  {t(apiErrorKey(request.error))}
                </Alert>
              )}
              <TextInput
                label={t("passwordReset.email")}
                type="email"
                autoComplete="username"
                withAsterisk
                key={form.key("email")}
                {...form.getInputProps("email")}
              />
              <Button type="submit" loading={request.isPending} disabled={session.isPending}>
                {t("passwordReset.submit")}
              </Button>
              <Button component={Link} to="/sign-in" variant="subtle">
                {t("passwordReset.toSignIn")}
              </Button>
            </Stack>
          </form>
        )}
      </Paper>
    </Center>
  );
}
