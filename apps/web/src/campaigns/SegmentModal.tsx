import {
  Button,
  Group,
  Input,
  Loader,
  Modal,
  SegmentedControl,
  Select,
  SimpleGrid,
  Stack,
  Text,
  TextInput,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { useDebouncedValue } from "@mantine/hooks";
import { notifications } from "@mantine/notifications";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import { useListEnquiryTypes } from "../api/generated/endpoints/enquiry-type-controller/enquiry-type-controller";
import { useListLeadSources } from "../api/generated/endpoints/lead-source-controller/lead-source-controller";
import { useListStages } from "../api/generated/endpoints/lifecycle-stage-controller/lifecycle-stage-controller";
import {
  getListSegmentsQueryKey,
  previewSegment,
  useCreateSegment,
  useUpdateSegment,
} from "../api/generated/endpoints/segment-controller/segment-controller";
import type { SegmentResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useSelectState } from "../customers/selectState";
import { AudienceSummary } from "./AudienceSummary";
import { AUDIENCES, PERIODS, type RuleValues, toRule, toValues } from "./segmentRule";

/** Adds or changes a segment, showing who it picks while the conditions are chosen. */
export function SegmentModal(props: { segment?: SegmentResponse; onClose: () => void }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const selectState = useSelectState();
  const { segment } = props;
  const form = useForm<RuleValues & { name: string }>({
    initialValues: { name: segment?.name ?? "", ...toValues(segment?.rule) },
    validate: { name: (value) => (value.trim() === "" ? t("segment.nameRequired") : null) },
  });
  const stages = useListStages({ kind: "CUSTOMER" });
  const sources = useListLeadSources({ pageSize: 100 });
  const enquiryTypes = useListEnquiryTypes({ pageSize: 100 });
  const [rule] = useDebouncedValue(toRule(form.values), 300);
  const preview = useQuery({
    queryKey: [...getListSegmentsQueryKey(), "preview", rule],
    queryFn: ({ signal }) => previewSegment(rule, { signal }),
  });
  const saved = {
    onSuccess: () => {
      notifications.show({ color: "green", message: t("segment.saved") });
      void queryClient.invalidateQueries({ queryKey: getListSegmentsQueryKey() });
      props.onClose();
    },
    onError: (error: unknown) => {
      notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    },
  };
  const create = useCreateSegment({ mutation: saved });
  const update = useUpdateSegment({ mutation: saved });
  const periods = PERIODS.map((value) => ({ value, label: t(`segment.periods.${value}`) }));
  const options = (rows: { id: string; name: string }[] | undefined) =>
    (rows ?? []).map((row) => ({ value: row.id, label: row.name }));

  return (
    <Modal
      opened
      onClose={props.onClose}
      size="lg"
      title={t(segment ? "segment.edit" : "segment.new")}
    >
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          const data = { name: values.name.trim(), rule: toRule(values) };
          if (segment) {
            update.mutate({ id: segment.id, data: { ...data, version: segment.version } });
          } else {
            create.mutate({ data });
          }
        })}
      >
        <Stack>
          <TextInput
            label={t("segment.name")}
            withAsterisk
            maxLength={100}
            {...form.getInputProps("name")}
          />
          <Input.Wrapper label={t("segment.who")} labelElement="div">
            <div>
              <SegmentedControl
                aria-label={t("segment.who")}
                data={AUDIENCES.map((value) => ({
                  value,
                  label: t(`segment.audiences.${value}`),
                }))}
                {...form.getInputProps("who")}
              />
            </div>
          </Input.Wrapper>
          <SimpleGrid cols={{ base: 1, sm: 2 }}>
            {form.values.who === "CUSTOMERS" && (
              <>
                <Select
                  label={t("segment.status")}
                  clearable
                  data={options(stages.data)}
                  {...selectState(stages)}
                  {...form.getInputProps("stageId")}
                />
                <Select
                  label={t("segment.completed")}
                  clearable
                  data={periods}
                  {...form.getInputProps("completed")}
                />
              </>
            )}
            <Select
              label={t("segment.since")}
              clearable
              data={periods}
              {...form.getInputProps("since")}
            />
            <Select
              label={t("segment.source")}
              clearable
              data={options(sources.data?.items)}
              {...selectState(sources)}
              {...form.getInputProps("sourceId")}
            />
            <Select
              label={t("segment.work")}
              clearable
              data={options(enquiryTypes.data?.items)}
              {...selectState(enquiryTypes)}
              {...form.getInputProps("enquiryTypeId")}
            />
            <TextInput label={t("segment.city")} maxLength={100} {...form.getInputProps("city")} />
          </SimpleGrid>
          {preview.data ? (
            <AudienceSummary audience={preview.data} />
          ) : preview.isError ? (
            <Text size="sm" c="red">
              {t(apiErrorKey(preview.error))}
            </Text>
          ) : (
            <Loader size="sm" aria-label={t("common.loading")} />
          )}
          <Group justify="flex-end">
            <Button variant="default" onClick={props.onClose}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" loading={create.isPending || update.isPending}>
              {t("common.save")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}
