import { Button, Center, Loader, Stack, Text } from "@mantine/core";
import { useTranslation } from "react-i18next";
import { Navigate, Outlet, useLocation } from "react-router";
import { LandingPage } from "../landing/LandingPage";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import { ApiError, apiErrorKey } from "../api/http";

/**
 * Pages behind this need a signed-in user. Without a session "/" shows the landing page (docs/adr/0024) and every
 * other page goes to the sign-in page, so links from emails still end there.
 */
export function RequireSession() {
  const { t } = useTranslation();
  const session = useGetSession();
  const { pathname } = useLocation();

  if (session.isPending) {
    return (
      <Center h="100vh">
        <Loader aria-label={t("common.loading")} />
      </Center>
    );
  }
  if (session.isError) {
    if (session.error instanceof ApiError && session.error.status === 401) {
      return pathname === "/" ? <LandingPage /> : <Navigate to="/sign-in" replace />;
    }
    return (
      <Center h="100vh">
        <Stack align="center">
          <Text>{t(apiErrorKey(session.error))}</Text>
          <Button onClick={() => void session.refetch()}>{t("common.retry")}</Button>
        </Stack>
      </Center>
    );
  }
  return <Outlet />;
}

/** Pages behind this need a chosen business as well. */
export function RequireTenant() {
  const session = useGetSession();
  if (session.data?.currentTenant === undefined) {
    return <Navigate to="/choose-business" replace />;
  }
  return <Outlet />;
}
