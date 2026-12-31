import { Alert, Center, Loader, Paper, Stack, Text } from "@mantine/core";
import { useEffect, useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router";
import { useCompleteMetaConnection } from "../api/generated/endpoints/meta-page-controller/meta-page-controller";
import {
  announceMetaResult,
  type MetaConnectionResult,
  readMetaCallback,
  takePopupMark,
} from "./metaConnection";

/**
 * Where Facebook sends the admin back after consent (docs/adr/0013-lead-ad-intake.md). It sits outside the session
 * guards, so a missing session ends as a failure here instead of a sign-in page in the small window. The code is
 * posted to the API from this page, with the session and the CSRF token; then the settings page is told the outcome.
 * In the small window the page closes itself, or says it is done when the browser keeps it open; in the app's own
 * tab (the window was blocked) it goes back to the settings.
 */
export function MetaCallbackPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  // Read once, before the address is cleaned
  const [params] = useState(() => new URLSearchParams(window.location.search));
  const [inPopup] = useState(takePopupMark);
  const [done, setDone] = useState<MetaConnectionResult | null>(null);
  const complete = useCompleteMetaConnection();
  // The state is used once on the server: never post it twice (React runs effects twice in development)
  const started = useRef(false);

  useEffect(() => {
    if (started.current) return;
    started.current = true;
    // The code should not stay in the address bar or the history
    window.history.replaceState(null, "", window.location.pathname);
    const finish = (result: MetaConnectionResult) => {
      announceMetaResult(result);
      if (inPopup) {
        setDone(result);
        window.close();
      } else {
        void navigate(`/settings/meta?meta=${result}`, { replace: true });
      }
    };
    const callback = readMetaCallback(params);
    if (callback.kind === "failed") {
      finish("failed");
      return;
    }
    complete.mutate(
      { data: { code: callback.code, state: callback.state } },
      {
        onSuccess: () => {
          finish("connected");
        },
        onError: () => {
          finish("failed");
        },
      },
    );
  }, [complete, inPopup, navigate, params]);

  return (
    <Center mih="100vh" bg="gray.0" p="md">
      <Paper p="xl" w="100%" maw={420}>
        {done === null ? (
          <Stack align="center">
            <Loader size="sm" aria-label={t("common.loading")} />
            <Text size="sm">{t("meta.finishing")}</Text>
          </Stack>
        ) : (
          <Alert color={done === "connected" ? "green" : "red"} role="status">
            {t(done === "connected" ? "meta.doneClose" : "meta.failedClose")}
          </Alert>
        )}
      </Paper>
    </Center>
  );
}
