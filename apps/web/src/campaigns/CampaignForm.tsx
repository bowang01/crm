import {
  Alert,
  Button,
  Group,
  Loader,
  Paper,
  Select,
  SimpleGrid,
  Stack,
  Text,
  TextInput,
  Textarea,
} from "@mantine/core";
import { DateTimePicker } from "@mantine/dates";
import { useForm } from "@mantine/form";
import { useDebouncedValue } from "@mantine/hooks";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import dayjs from "dayjs";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, useNavigate } from "react-router";
import {
  getGetCampaignQueryKey,
  getListCampaignsQueryKey,
  useCreateCampaign,
  usePreviewCampaignAudience,
  useUpdateCampaign,
} from "../api/generated/endpoints/campaign-controller/campaign-controller";
import {
  useGetSegment,
  useListSegments,
} from "../api/generated/endpoints/segment-controller/segment-controller";
import {
  SaveCampaignRequestRepeatEvery,
  type CampaignResponse,
  type SaveCampaignRequest,
} from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useTenantTimeZone, wallClock } from "../home/tenantTime";
import { HintLabel } from "../shared/ui/HintLabel";
import { AudienceSummary } from "./AudienceSummary";

export function CampaignForm({ campaign }: { campaign?: CampaignResponse }) {
  const { t } = useTranslation();
  const zone = useTenantTimeZone();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [search, setSearch] = useState("");
  const [q] = useDebouncedValue(search.trim(), 250);
  const form = useForm({
    initialValues: {
      name: campaign?.name ?? "",
      segmentId: campaign?.segmentId ?? "",
      subject: campaign?.subject ?? "",
      body: campaign?.body ?? "",
      repeatEvery: campaign?.repeatEvery ?? SaveCampaignRequestRepeatEvery.ONCE,
      firstSendAt: campaign?.firstSendAt
        ? wallClock(campaign.firstSendAt, zone)
        : (null as string | null),
    },
    validate: {
      name: (value) => (value.trim() ? null : t("campaign.nameRequired")),
      segmentId: (value) => (value ? null : t("campaign.segmentRequired")),
    },
  });
  const segments = useListSegments({ q: q || undefined, pageSize: 50 });
  const selected = useGetSegment(form.values.segmentId, {
    query: { enabled: Boolean(form.values.segmentId) },
  });
  const preview = usePreviewCampaignAudience(
    { segmentId: form.values.segmentId, campaignId: campaign?.id },
    { query: { enabled: Boolean(form.values.segmentId) } },
  );
  const rows = segments.data?.items ?? [];
  const options = new Map(rows.map((segment) => [segment.id, segment.name]));
  if (selected.data) options.set(selected.data.id, selected.data.name);
  const saved = {
    onSuccess: (response: CampaignResponse) => {
      queryClient.setQueryData(getGetCampaignQueryKey(response.id), response);
      void queryClient.invalidateQueries({ queryKey: getListCampaignsQueryKey() });
      notifications.show({ color: "green", message: t("common.saved") });
      if (!campaign) void navigate(`/campaigns/${response.id}`, { replace: true });
    },
    onError: (error: unknown) =>
      notifications.show({ color: "red", message: t(apiErrorKey(error)) }),
  };
  const create = useCreateCampaign({ mutation: saved });
  const update = useUpdateCampaign({ mutation: saved });
  const pending = create.isPending || update.isPending;

  const save = (values: typeof form.values, schedule: boolean) => {
    const original = campaign?.firstSendAt;
    const firstSendAt =
      original && values.firstSendAt === wallClock(original, zone)
        ? original
        : values.firstSendAt
          ? dayjs.tz(values.firstSendAt, zone).toISOString()
          : undefined;
    if (schedule) {
      if (!values.subject.trim()) form.setFieldError("subject", t("campaign.subjectRequired"));
      if (!values.body.trim()) form.setFieldError("body", t("campaign.bodyRequired"));
      if (!firstSendAt) {
        form.setFieldError("firstSendAt", t("campaign.futureRequired"));
        return;
      }
      if (!values.subject.trim() || !values.body.trim() || !preview.isSuccess) return;
    }
    const data: SaveCampaignRequest = {
      ...values,
      name: values.name.trim(),
      firstSendAt,
      schedule,
      version: campaign?.version,
    };
    const submit = () => {
      if (campaign) update.mutate({ id: campaign.id, data });
      else create.mutate({ data });
    };
    if (!schedule) {
      submit();
      return;
    }
    modals.openConfirmModal({
      title: t("campaign.schedule"),
      children: <Text size="sm">{t("campaign.scheduleConfirm")}</Text>,
      labels: { confirm: t("campaign.schedule"), cancel: t("common.cancel") },
      onConfirm: submit,
    });
  };

  return (
    <Paper withBorder p="md">
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          save(values, false);
        })}
      >
        <Stack>
          <SimpleGrid cols={{ base: 1, sm: 2 }}>
            <TextInput
              label={t("campaign.name")}
              maxLength={200}
              withAsterisk
              {...form.getInputProps("name")}
            />
            <Select
              label={t("campaign.segment")}
              searchable
              withAsterisk
              data={Array.from(options, ([value, label]) => ({ value, label }))}
              filter={({ options: available }) => available}
              onSearchChange={setSearch}
              nothingFoundMessage={t("campaign.noSegments")}
              value={form.values.segmentId || null}
              onChange={(value) => {
                form.setFieldValue("segmentId", value ?? "");
              }}
              error={form.errors.segmentId}
            />
          </SimpleGrid>
          {segments.isError && <Alert color="red">{t(apiErrorKey(segments.error))}</Alert>}
          {segments.data?.total === 0 && !q && (
            <Text size="sm" c="dimmed">
              {t("campaign.createSegmentHint")}{" "}
              <Text component={Link} to="/campaigns?tab=segments" c="blue" inherit>
                {t("segment.title")}
              </Text>
            </Text>
          )}
          {preview.data ? (
            <AudienceSummary
              audience={preview.data.audience}
              previouslyReached={preview.data.previouslyReached}
            />
          ) : preview.isError ? (
            <Alert color="red">{t(apiErrorKey(preview.error))}</Alert>
          ) : (
            form.values.segmentId && <Loader size="sm" aria-label={t("common.loading")} />
          )}
          <TextInput
            label={t("campaign.subject")}
            maxLength={300}
            {...form.getInputProps("subject")}
          />
          <Textarea
            label={t("campaign.body")}
            description={t("campaign.personalise")}
            minRows={6}
            maxLength={5000}
            {...form.getInputProps("body")}
          />
          <SimpleGrid cols={{ base: 1, sm: 2 }}>
            <DateTimePicker
              label={<HintLabel label={t("campaign.sendTime")} hint={zone} />}
              clearable
              valueFormat="DD/MM/YYYY h:mm A"
              {...form.getInputProps("firstSendAt")}
            />
            <Select
              label={t("campaign.repeat")}
              allowDeselect={false}
              data={Object.values(SaveCampaignRequestRepeatEvery).map((value) => ({
                value,
                label: t(`campaign.repeats.${value}`),
              }))}
              {...form.getInputProps("repeatEvery")}
            />
          </SimpleGrid>
          <Group justify="flex-end">
            <Button type="submit" variant="default" loading={pending}>
              {t("campaign.saveDraft")}
            </Button>
            <Button
              type="button"
              loading={pending}
              disabled={!preview.isSuccess}
              onClick={() => {
                form.onSubmit((values) => {
                  save(values, true);
                })();
              }}
            >
              {t("campaign.schedule")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Paper>
  );
}
