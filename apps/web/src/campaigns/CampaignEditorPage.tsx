import { Alert, Badge, Button, Group, Loader, Paper, Stack, Text, Title } from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { ArrowLeft } from "lucide-react";
import { useTranslation } from "react-i18next";
import { Link, useParams } from "react-router";
import {
  getGetCampaignQueryKey,
  getListCampaignRecipientsQueryKey,
  getListCampaignsQueryKey,
  useChangeCampaignSchedule,
  useGetCampaign,
} from "../api/generated/endpoints/campaign-controller/campaign-controller";
import type { CampaignResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDateTime } from "../shared/format";
import { CampaignForm } from "./CampaignForm";
import { CampaignRecipients } from "./CampaignRecipients";
import { useMayUseCampaigns } from "./useMayUseCampaigns";

export function CampaignEditorPage() {
  const { id } = useParams();
  const { t } = useTranslation();
  const allowed = useMayUseCampaigns();

  if (!allowed) return <Alert color="yellow">{t("errors.FORBIDDEN")}</Alert>;

  return (
    <Stack gap="lg">
      <Group>
        <Button
          component={Link}
          to="/campaigns"
          variant="subtle"
          leftSection={<ArrowLeft size={16} />}
        >
          {t("nav.campaigns")}
        </Button>
      </Group>
      {id === undefined ? (
        <>
          <Title order={2}>{t("campaign.new")}</Title>
          <CampaignForm />
        </>
      ) : (
        <ExistingCampaign key={id} id={id} />
      )}
    </Stack>
  );
}

function ExistingCampaign({ id }: { id: string }) {
  const { t } = useTranslation();
  const campaign = useGetCampaign(id);
  if (campaign.isPending) return <Loader size="sm" aria-label={t("common.loading")} />;
  if (campaign.isError) return <Alert color="red">{t(apiErrorKey(campaign.error))}</Alert>;
  const data = campaign.data;
  const editable = data.status === "DRAFT" || data.status === "PAUSED";

  return (
    <Stack gap="lg">
      <Group>
        <Title order={2}>{data.name}</Title>
        <Badge variant="light">{t(`campaign.statuses.${data.status}`)}</Badge>
      </Group>
      {data.status !== "DRAFT" && <CampaignSchedule campaign={data} />}
      {editable && <CampaignForm key={data.version} campaign={data} />}
      <CampaignRecipients id={id} />
    </Stack>
  );
}

function CampaignSchedule({ campaign }: { campaign: CampaignResponse }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatDateTime = useFormatDateTime();
  const change = useChangeCampaignSchedule({
    mutation: {
      onSuccess: (updated) => {
        queryClient.setQueryData(getGetCampaignQueryKey(updated.id), updated);
        void queryClient.invalidateQueries({ queryKey: getListCampaignsQueryKey() });
        void queryClient.invalidateQueries({
          queryKey: getListCampaignRecipientsQueryKey(updated.id),
        });
      },
      onError: (error) => notifications.show({ color: "red", message: t(apiErrorKey(error)) }),
    },
  });
  const pause = campaign.status === "SCHEDULED";
  const alterSchedule = () => {
    change.mutate({ id: campaign.id, data: { version: campaign.version, pause } });
  };

  return (
    <Paper withBorder p="md">
      <Stack gap="xs">
        <Group justify="space-between">
          <Text fw={600}>{campaign.subject}</Text>
          {campaign.status !== "SENT" && (
            <Button
              variant="default"
              loading={change.isPending}
              onClick={() => {
                if (!pause) {
                  alterSchedule();
                  return;
                }
                modals.openConfirmModal({
                  title: t("campaign.pause"),
                  children: <Text size="sm">{t("campaign.pauseConfirm")}</Text>,
                  labels: { confirm: t("campaign.pause"), cancel: t("common.cancel") },
                  onConfirm: alterSchedule,
                });
              }}
            >
              {t(pause ? "campaign.pause" : "campaign.resume")}
            </Button>
          )}
        </Group>
        <Text size="sm" c="dimmed">
          {t(`campaign.repeats.${campaign.repeatEvery}`)}
          {campaign.nextSendAt && ` · ${formatDateTime(campaign.nextSendAt)}`}
        </Text>
        {!pause && campaign.status === "PAUSED" ? null : (
          <Text size="sm" style={{ whiteSpace: "pre-wrap", overflowWrap: "anywhere" }}>
            {campaign.body}
          </Text>
        )}
      </Stack>
    </Paper>
  );
}
