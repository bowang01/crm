import { Button, Group, MultiSelect, Select, Stack, Textarea } from "@mantine/core";
import { useDebouncedValue } from "@mantine/hooks";
import { useState } from "react";
import { useForm } from "@mantine/form";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import { FormPanel } from "../shared/ui/FormPanel";
import { useFormPanel } from "../shared/ui/useFormPanel";
import {
  useCreateActivity,
  useListMentionable,
  useUpdateActivity,
} from "../api/generated/endpoints/activity-controller/activity-controller";
import type { ActivityResponse } from "../api/generated/model";
import { ActivityResponseType } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { type WorkSubject, refreshWork } from "./workCache";

/** Logs an activity on a record, or changes one the member wrote. */
export function ActivityModal(props: {
  subject: WorkSubject;
  activity?: ActivityResponse;
  /** The type a new activity starts with. */
  newType?: ActivityResponseType;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const { activity } = props;
  const { close, panel } = useFormPanel(props.onClose);
  const done = {
    onSuccess: () => {
      notifications.show({ color: "green", message: t("common.saved") });
      void refreshWork(queryClient);
      close();
    },
    onError: (error: unknown) => {
      notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    },
  };
  const create = useCreateActivity({ mutation: done });
  const update = useUpdateActivity({ mutation: done });
  const form = useForm({
    initialValues: {
      type: activity?.type ?? props.newType ?? ActivityResponseType.CALL,
      content: activity?.content ?? "",
      mentionIds: [] as string[],
    },
    validate: {
      content: (value) => (value.trim() === "" ? t("activity.contentRequired") : null),
    },
  });
  const types = Object.values(ActivityResponseType).map((type) => ({
    value: type,
    label: t(`activity.types.${type}`),
  }));

  return (
    <FormPanel panel={panel} title={activity ? t("activity.edit") : t("activity.log")} size="lg">
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          const { type } = values;
          const content = values.content.trim();
          if (activity) {
            update.mutate({
              id: activity.id,
              data: { type, content, occurredAt: activity.occurredAt, version: activity.version },
            });
          } else {
            create.mutate({
              data: {
                ...props.subject,
                type,
                content,
                ...(type === "NOTE" && values.mentionIds.length > 0
                  ? { mentionIds: values.mentionIds }
                  : {}),
              },
            });
          }
        })}
      >
        <Stack gap="sm">
          <Select
            label={t("activity.type")}
            allowDeselect={false}
            data={types}
            {...form.getInputProps("type")}
          />
          <Textarea
            label={t("activity.content")}
            required
            autosize
            minRows={4}
            maxLength={10000}
            data-autofocus
            {...form.getInputProps("content")}
          />
          {!activity && form.values.type === "NOTE" && (
            <Mentions
              subject={props.subject}
              value={form.values.mentionIds}
              onChange={(ids) => {
                form.setFieldValue("mentionIds", ids);
              }}
            />
          )}
          <Group justify="flex-end">
            <Button variant="default" onClick={close}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" loading={create.isPending || update.isPending}>
              {t("common.save")}
            </Button>
          </Group>
        </Stack>
      </form>
    </FormPanel>
  );
}

/** Colleagues who may open the record, to tell about a note. Only they are offered. */
function Mentions(props: {
  subject: WorkSubject;
  value: string[];
  onChange: (ids: string[]) => void;
}) {
  const { t } = useTranslation();
  const [search, setSearch] = useState("");
  const [q] = useDebouncedValue(search.trim(), 300);
  const mentionable = useListMentionable({ ...props.subject, pageSize: 20, ...(q ? { q } : {}) });
  // Names of colleagues chosen before, so a chosen one keeps its name while another search is shown
  const [known, setKnown] = useState<Record<string, string>>({});
  const found = mentionable.data?.items ?? [];
  if (found.some((member) => known[member.id] !== member.name)) {
    setKnown((current) => ({
      ...current,
      ...Object.fromEntries(found.map((member) => [member.id, member.name])),
    }));
  }
  const options = [
    ...found.map((member) => ({ value: member.id, label: member.name })),
    ...props.value
      .filter((id) => !found.some((member) => member.id === id))
      .map((id) => ({ value: id, label: known[id] ?? id })),
  ];
  return (
    <MultiSelect
      label={t("activity.tell")}
      description={t("activity.tellHint")}
      searchable
      data={options}
      value={props.value}
      searchValue={search}
      onSearchChange={setSearch}
      onChange={props.onChange}
      filter={({ options: all }) => all}
      nothingFoundMessage={mentionable.isFetching ? t("common.loading") : t("activity.tellNobody")}
    />
  );
}
