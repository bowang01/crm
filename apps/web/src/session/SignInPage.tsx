import {
  Alert,
  Anchor,
  Button,
  Center,
  Paper,
  PasswordInput,
  Stack,
  Text,
  TextInput,
  Title,
} from "@mantine/core";
import { isEmail, isNotEmpty, useForm } from "@mantine/form";
import { useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import { Link, Navigate, useNavigate } from "react-router";
import { useLogin } from "../api/generated/endpoints/auth-controller/auth-controller";
import { FORGOT_PASSWORD_PATH } from "./ForgotPasswordPage";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import { apiErrorKey } from "../api/http";
import { SUPPORT_EMAIL, accountRequestLink } from "../shared/contact/accountRequest";
import { BrandHeader } from "../shared/ui/BrandHeader";
import { DevAccounts } from "./DevAccounts";
import { startNewSession } from "./sessionCache";

export function SignInPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  // Also fetches the CSRF cookie the sign-in request needs
  const session = useGetSession();
  const login = useLogin({
    mutation: {
      onSuccess: (signedIn) => {
        startNewSession(queryClient, signedIn);
        void navigate(signedIn.currentTenant === undefined ? "/choose-business" : "/", {
          replace: true,
        });
      },
    },
  });
  const form = useForm({
    mode: "uncontrolled",
    initialValues: { email: "", password: "" },
    validate: {
      email: isEmail(t("signIn.emailInvalid")),
      password: isNotEmpty(t("signIn.passwordRequired")),
    },
  });

  if (session.isSuccess) {
    return <Navigate to="/" replace />;
  }

  return (
    <Center mih="100vh" p="md" className="crm-auth-bg" style={{ flexDirection: "column" }}>
      <BrandHeader />
      <Paper withBorder shadow="md" p="xl" w="100%" maw={400}>
        <form
          noValidate
          onSubmit={form.onSubmit((values) => {
            login.mutate({ data: values });
          })}
        >
          <Stack>
            <Title order={2}>{t("signIn.title")}</Title>
            {login.isError && (
              <Alert color="red" role="alert">
                {t(apiErrorKey(login.error))}
              </Alert>
            )}
            <TextInput
              label={t("signIn.email")}
              type="email"
              autoComplete="username"
              withAsterisk
              key={form.key("email")}
              {...form.getInputProps("email")}
            />
            <PasswordInput
              label={t("signIn.password")}
              autoComplete="current-password"
              withAsterisk
              key={form.key("password")}
              {...form.getInputProps("password")}
            />
            <Anchor component={Link} to={FORGOT_PASSWORD_PATH} size="sm" mt={-8} ta="right">
              {t("signIn.forgot")}
            </Anchor>
            {/* The first session request also brings the CSRF cookie the sign-in needs */}
            <Button type="submit" loading={login.isPending} disabled={session.isPending}>
              {t("signIn.submit")}
            </Button>
          </Stack>
        </form>
      </Paper>
      <Text size="sm" c="dimmed" mt="md">
        {t("signIn.noAccount")}{" "}
        <Anchor href={accountRequestLink(t("contact.accountSubject"))}>{SUPPORT_EMAIL}</Anchor>
      </Text>
      <Anchor component={Link} to="/" size="sm" mt="xs">
        {t("signIn.backHome")}
      </Anchor>
      <DevAccounts
        pending={login.isPending || session.isPending}
        onSignIn={(email, password) => {
          login.mutate({ data: { email, password } });
        }}
      />
    </Center>
  );
}
