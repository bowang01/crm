import { Badge, Button, Group, Paper, Stack, Text, Title } from "@mantine/core";
import { useTranslation } from "react-i18next";
import { useListDevAccounts } from "../api/generated/endpoints/dev-account-controller/dev-account-controller";
import type { DevAccountResponse } from "../api/generated/model";

/**
 * Local development only: the members of the development businesses, one click each to sign in and to
 * switch role. The server answers with accounts only when its development seed password is set, so
 * nothing shows in production.
 */
export function DevAccounts(props: {
  pending: boolean;
  onSignIn: (email: string, password: string) => void;
}) {
  const { t } = useTranslation();
  const dev = useListDevAccounts({ query: { retry: false, staleTime: Infinity } });
  const password = dev.data?.password;
  const accounts = dev.data?.accounts ?? [];
  if (password === undefined || accounts.length === 0) return null;

  const businesses = [...new Set(accounts.map((account) => account.business))];
  return (
    <Paper withBorder p="md" w="100%" maw={400} mt="md" bg="yellow.0">
      <Stack gap="sm">
        <Group justify="space-between">
          <Title order={5}>{t("signIn.dev.title")}</Title>
          <Badge color="yellow" variant="light">
            {t("signIn.dev.badge")}
          </Badge>
        </Group>
        {businesses.map((business) => (
          <Stack key={business} gap={4}>
            <Text size="xs" fw={600} c="dimmed">
              {business}
            </Text>
            {accounts
              .filter((account) => account.business === business)
              .map((account) => (
                <AccountRow
                  key={`${business}/${account.email}`}
                  account={account}
                  pending={props.pending}
                  onSignIn={() => {
                    props.onSignIn(account.email, password);
                  }}
                />
              ))}
          </Stack>
        ))}
      </Stack>
    </Paper>
  );
}

function AccountRow(props: {
  account: DevAccountResponse;
  pending: boolean;
  onSignIn: () => void;
}) {
  const { t } = useTranslation();
  const { account } = props;
  return (
    <Button
      variant="default"
      size="xs"
      justify="space-between"
      fullWidth
      disabled={props.pending || !account.active}
      onClick={props.onSignIn}
      aria-label={t("signIn.dev.signInAs", { name: account.name, business: account.business })}
    >
      <span>{account.name}</span>
      <Text span size="xs" c="dimmed">
        {[account.role, account.team, account.active ? undefined : t("signIn.dev.inactive")]
          .filter((part) => part !== undefined)
          .join(" · ")}
      </Text>
    </Button>
  );
}
