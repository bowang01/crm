import { Alert, Button, Center, Loader, Paper, Stack, Text, Title } from "@mantine/core";
import { useTranslation } from "react-i18next";
import { useLocation } from "react-router";
import {
  useGetUnsubscribePage,
  useUnsubscribeFromCampaigns,
} from "../api/generated/endpoints/public-unsubscribe-controller/public-unsubscribe-controller";
import { ApiError, apiErrorKey } from "../api/http";

export function UnsubscribePage() {
  const { t } = useTranslation();
  const { hash } = useLocation();
  const token = new URLSearchParams(hash.slice(1)).get("token") ?? "";
  const valid = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(token);
  const page = useGetUnsubscribePage(
    { token },
    {
      query: { enabled: valid, retry: false, gcTime: 0 },
    },
  );
  const unsubscribe = useUnsubscribeFromCampaigns();

  return (
    <Center mih="100vh" bg="gray.0" p="md">
      <Paper withBorder p="xl" w="100%" maw={460}>
        <Stack>
          <Title order={2}>{t("campaign.unsubscribeTitle")}</Title>
          {!valid || (page.error instanceof ApiError && page.error.status === 404) ? (
            <Alert color="yellow">{t("campaign.invalidLink")}</Alert>
          ) : page.isError ? (
            <Alert color="red">{t(apiErrorKey(page.error))}</Alert>
          ) : page.isPending ? (
            <Loader size="sm" aria-label={t("common.loading")} />
          ) : unsubscribe.isSuccess ? (
            <Alert color="green" role="status">
              {t("campaign.unsubscribedMessage", { business: page.data.business })}
            </Alert>
          ) : (
            <>
              <Text size="sm">
                {t("campaign.unsubscribePrompt", { business: page.data.business })}
              </Text>
              {unsubscribe.isError && (
                <Alert color="red">{t(apiErrorKey(unsubscribe.error))}</Alert>
              )}
              <Button
                loading={unsubscribe.isPending}
                onClick={() => {
                  unsubscribe.mutate({ data: { token } });
                }}
              >
                {t("campaign.unsubscribeTitle")}
              </Button>
            </>
          )}
        </Stack>
      </Paper>
    </Center>
  );
}
