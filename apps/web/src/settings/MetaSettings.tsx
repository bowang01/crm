import {
  Alert,
  Badge,
  Button,
  Code,
  Group,
  Loader,
  Select,
  Stack,
  Table,
  Text,
  Title,
} from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useCallback, useEffect } from "react";
import { useTranslation } from "react-i18next";
import { useSearchParams } from "react-router";
import { useListLeadSources } from "../api/generated/endpoints/lead-source-controller/lead-source-controller";
import {
  getGetMetaConnectionQueryKey,
  useDisconnectMeta,
  useGetMetaConnection,
  useLinkMetaPage,
  useStartMetaConnection,
} from "../api/generated/endpoints/meta-page-controller/meta-page-controller";
import type { MetaPageResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import {
  isMetaConnectionResult,
  listenForMetaResult,
  markPopup,
  META_POPUP_NAME,
  type MetaConnectionResult,
} from "./metaConnection";

/**
 * The Facebook Pages of the business: their Facebook lead ads and their Instagram lead ads each go to the pool of
 * the platform source chosen for that platform (docs/adr/0013-lead-ad-intake.md).
 */
export function MetaSettings() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const connection = useGetMetaConnection();
  const sources = useListLeadSources({ active: true, page: 1, pageSize: 100 });
  const [search, setSearch] = useSearchParams();
  const result = search.get("meta");
  const refresh = () => queryClient.invalidateQueries({ queryKey: getGetMetaConnectionQueryKey() });
  const onError = (error: unknown) => {
    notifications.show({ color: "red", message: t(apiErrorKey(error)) });
  };
  const start = useStartMetaConnection();
  // Facebook asks for consent in a small window, which goes to the callback page and closes itself
  const connect = () => {
    // Opened now, in the click: a window opened after the request returns would be blocked
    const popup = window.open("", META_POPUP_NAME, "popup,width=600,height=720");
    if (popup !== null) {
      markPopup(popup);
      try {
        popup.document.title = t("meta.connect");
        popup.document.body.textContent = t("meta.opening");
      } catch {
        // A window of this name already shows Facebook: it is simply sent to the new address
      }
    }
    start.mutate(undefined, {
      onSuccess: ({ authorizationUrl }) => {
        if (popup === null) {
          // Blocked anyway: consent in this tab; the callback page brings the admin back here
          window.location.assign(authorizationUrl);
        } else {
          popup.location.href = authorizationUrl;
          popup.focus();
        }
      },
      onError: (error) => {
        popup?.close();
        onError(error);
      },
    });
  };
  const disconnect = useDisconnectMeta({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("meta.disconnected") });
        void refresh();
      },
      onError,
    },
  });
  const link = useLinkMetaPage({
    mutation: {
      onSuccess: (updated) => {
        queryClient.setQueryData(getGetMetaConnectionQueryKey(), updated);
        notifications.show({ color: "green", message: t("common.saved") });
      },
      onError: (error) => {
        onError(error);
        void refresh();
      },
    },
  });

  const showResult = useCallback(
    (outcome: MetaConnectionResult) => {
      notifications.show({
        color: outcome === "connected" ? "green" : "red",
        message: t(outcome === "connected" ? "meta.nowConnected" : "meta.connectFailed"),
      });
      void queryClient.invalidateQueries({ queryKey: getGetMetaConnectionQueryKey() });
    },
    [queryClient, t],
  );

  // The outcome from the small window
  useEffect(() => listenForMetaResult(showResult), [showResult]);

  // The outcome when consent ran in this tab
  useEffect(() => {
    if (!isMetaConnectionResult(result)) return;
    showResult(result);
    setSearch(
      (previous) => {
        const next = new URLSearchParams(previous);
        next.delete("meta");
        return next;
      },
      { replace: true },
    );
  }, [result, showResult, setSearch]);

  if (connection.isPending) return <Loader size="sm" aria-label={t("common.loading")} />;
  if (connection.isError) return <Alert color="red">{t(apiErrorKey(connection.error))}</Alert>;
  const data = connection.data;
  const platformSources = (sources.data?.items ?? [])
    .filter((source) => source.kind === "PLATFORM")
    .map((source) => ({ value: source.id, label: source.name }));
  const needsReconnect = data.pages.some((page) => page.status === "NEEDS_RECONNECT");

  return (
    <Stack gap="md">
      <Title order={3}>{t("meta.title")}</Title>
      <Text size="sm" c="dimmed">
        {t("meta.hint")}
      </Text>
      {data.local && <Alert color="blue">{t("meta.local")}</Alert>}
      {!data.available ? (
        <Alert color="yellow">{t("meta.unavailable")}</Alert>
      ) : data.pages.length === 0 ? (
        <>
          <Text size="xs" c="dimmed">
            {t("meta.privacy")}
          </Text>
          <div>
            <Button
              loading={start.isPending}
              onClick={() => {
                connect();
              }}
            >
              {t("meta.connect")}
            </Button>
          </div>
        </>
      ) : (
        <>
          {needsReconnect && <Alert color="red">{t("meta.needsReconnectText")}</Alert>}
          {sources.isError && <Alert color="red">{t(apiErrorKey(sources.error))}</Alert>}
          {platformSources.length === 0 && sources.isSuccess && (
            <Alert color="yellow">{t("meta.noPlatformSource")}</Alert>
          )}
          <Table verticalSpacing="sm">
            <Table.Thead>
              <Table.Tr>
                <Table.Th>{t("meta.page")}</Table.Th>
                <Table.Th>{t("meta.status")}</Table.Th>
                <Table.Th>{t("meta.facebookSource")}</Table.Th>
                <Table.Th>{t("meta.instagramSource")}</Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {data.pages.map((page) => (
                <PageRow
                  key={page.id}
                  page={page}
                  sources={platformSources}
                  saving={link.isPending && link.variables.id === page.id}
                  onChange={(sourceId, instagramSourceId) => {
                    link.mutate({
                      id: page.id,
                      data: {
                        sourceId: sourceId ?? undefined,
                        instagramSourceId: instagramSourceId ?? undefined,
                        version: page.version,
                      },
                    });
                  }}
                />
              ))}
            </Table.Tbody>
          </Table>
          <Group>
            <Button
              variant={needsReconnect ? "filled" : "default"}
              loading={start.isPending}
              onClick={() => {
                connect();
              }}
            >
              {t("meta.connectAgain")}
            </Button>
            <Button
              variant="default"
              loading={disconnect.isPending}
              onClick={() => {
                modals.openConfirmModal({
                  title: t("meta.disconnectTitle"),
                  children: <Text size="sm">{t("meta.disconnectText")}</Text>,
                  labels: { confirm: t("meta.disconnect"), cancel: t("common.cancel") },
                  confirmProps: { color: "red" },
                  onConfirm: () => {
                    disconnect.mutate();
                  },
                });
              }}
            >
              {t("meta.disconnect")}
            </Button>
          </Group>
        </>
      )}
      {data.available && (
        <Stack gap={4}>
          <Text size="sm" fw={600}>
            {t("meta.webhook")}
          </Text>
          <Code block style={{ wordBreak: "break-all" }}>
            {data.webhookUrl}
          </Code>
          <Text size="xs" c="dimmed">
            {t("meta.webhookNote")}
          </Text>
        </Stack>
      )}
    </Stack>
  );
}

type SourceOption = { value: string; label: string };

/** A source hidden after it was chosen is no longer in the list of shown sources; keep it visible on its Page. */
function withChosen(sources: SourceOption[], chosen: string | undefined, hiddenLabel: string) {
  return chosen === undefined || sources.some((source) => source.value === chosen)
    ? sources
    : [...sources, { value: chosen, label: hiddenLabel }];
}

function PageRow(props: {
  page: MetaPageResponse;
  sources: SourceOption[];
  saving: boolean;
  onChange: (sourceId: string | null, instagramSourceId: string | null) => void;
}) {
  const { t } = useTranslation();
  const { page } = props;
  const broken = page.status === "NEEDS_RECONNECT";
  const facebook = page.sourceId ?? null;
  const instagram = page.instagramSourceId ?? null;
  const taking = facebook !== null || instagram !== null;
  const sourceSelect = (
    label: string,
    value: string | null,
    change: (next: string | null) => void,
  ) => (
    <Select
      aria-label={`${page.pageName}: ${label}`}
      placeholder={t("meta.sourcePlaceholder")}
      data={withChosen(props.sources, value ?? undefined, t("meta.hiddenSource"))}
      value={value}
      clearable
      disabled={props.saving || (broken && value === null)}
      onChange={(next) => {
        if (next !== value) change(next);
      }}
    />
  );
  return (
    <Table.Tr>
      <Table.Td>
        <Text size="sm" fw={500}>
          {page.pageName}
        </Text>
      </Table.Td>
      <Table.Td>
        <Group gap={6}>
          <Badge color={broken ? "red" : "green"} variant="light">
            {t(`meta.statuses.${page.status}`)}
          </Badge>
          {!broken && taking && (
            <Badge color="indigo" variant="light">
              {t("meta.takingLeads")}
            </Badge>
          )}
        </Group>
      </Table.Td>
      <Table.Td>
        {sourceSelect(t("meta.facebookSource"), facebook, (next) => {
          props.onChange(next, instagram);
        })}
      </Table.Td>
      <Table.Td>
        {sourceSelect(t("meta.instagramSource"), instagram, (next) => {
          props.onChange(facebook, next);
        })}
      </Table.Td>
    </Table.Tr>
  );
}
