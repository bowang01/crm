import { Alert, Button, Center, Paper, Stack, Text, Title } from "@mantine/core";
import { useQueryClient } from "@tanstack/react-query";
import { Building2 } from "lucide-react";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router";
import {
  useGetSession,
  useSwitchTenant,
} from "../api/generated/endpoints/session-controller/session-controller";
import { apiErrorKey } from "../api/http";
import { BrandHeader } from "../shared/ui/BrandHeader";
import { SignOutButton } from "./SignOutButton";
import { startNewSession } from "./sessionCache";

/** After signing in with several businesses, or none that can be entered. */
export function ChooseBusinessPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const session = useGetSession();
  const choose = useSwitchTenant({
    mutation: {
      onSuccess: (entered) => {
        startNewSession(queryClient, entered);
        void navigate("/", { replace: true });
      },
    },
  });
  const tenants = session.data?.tenants ?? [];

  return (
    <Center mih="100vh" p="md" className="crm-auth-bg" style={{ flexDirection: "column" }}>
      <BrandHeader />
      <Paper withBorder shadow="md" p="xl" w="100%" maw={440}>
        <Stack>
          <Title order={2}>{t("chooseBusiness.title")}</Title>
          {choose.isError && (
            <Alert color="red" role="alert">
              {t(apiErrorKey(choose.error))}
            </Alert>
          )}
          {tenants.length === 0 ? (
            <Text>{t("chooseBusiness.none")}</Text>
          ) : (
            <>
              <Text c="dimmed">{t("chooseBusiness.intro")}</Text>
              {tenants.map((tenant) => (
                <Button
                  key={tenant.id}
                  variant="default"
                  justify="flex-start"
                  leftSection={<Building2 size={18} />}
                  loading={choose.isPending && choose.variables.data.tenantId === tenant.id}
                  onClick={() => {
                    choose.mutate({ data: { tenantId: tenant.id } });
                  }}
                >
                  {tenant.name}
                </Button>
              ))}
            </>
          )}
          <SignOutButton />
        </Stack>
      </Paper>
    </Center>
  );
}
