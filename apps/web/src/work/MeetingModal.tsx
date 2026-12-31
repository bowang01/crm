import {
  Button,
  Group,
  Modal,
  NumberInput,
  Select,
  Stack,
  TagsInput,
  Text,
  TextInput,
  Textarea,
} from "@mantine/core";
import { DateTimePicker } from "@mantine/dates";
import { useForm } from "@mantine/form";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import { FormPanel } from "../shared/ui/FormPanel";
import { useFormPanel } from "../shared/ui/useFormPanel";
import {
  useCreateMeeting,
  useSaveMeetingResult,
  useUpdateMeeting,
} from "../api/generated/endpoints/meeting-controller/meeting-controller";
import type { MeetingResponse } from "../api/generated/model";
import { MeetingResponseType } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useTenantTimeZone, wallClock } from "../home/tenantTime";
import { type MeetingDraft, recordSubject, toInstant } from "./meetingDraft";
import { MeetingRecordPicker } from "./MeetingRecordPicker";
import { type WorkSubject, refreshWork } from "./workCache";

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

/**
 * Plans a meeting on a record, or changes a planned one. Without a record (the home calendar) the
 * member chooses the customer, and a lead or project of it. Times are wall-clock times in the
 * business's time zone, as the calendar shows them, whatever the clock of the member's computer.
 */
export function MeetingModal(props: {
  subject?: WorkSubject;
  meeting?: MeetingResponse;
  /** Where a new meeting starts, e.g. the slot clicked in the calendar. */
  initial?: MeetingDraft;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const zone = useTenantTimeZone();
  const { meeting } = props;
  const choosesRecord = meeting === undefined && props.subject === undefined;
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
  const create = useCreateMeeting({ mutation: done });
  const update = useUpdateMeeting({ mutation: done });
  const form = useForm<{
    type: string;
    title: string;
    startsAt: string | null;
    durationMinutes: number | string;
    place: string;
    attendees: string[];
    note: string;
    customerId: string | null;
    record: string | null;
  }>({
    initialValues: {
      type: meeting?.type ?? MeetingResponseType.SITE,
      title: meeting?.title ?? "",
      startsAt: meeting ? wallClock(meeting.startsAt, zone) : (props.initial?.startsAt ?? null),
      durationMinutes: meeting?.durationMinutes ?? props.initial?.durationMinutes ?? 60,
      place: meeting?.place ?? "",
      attendees: meeting?.attendees ?? [],
      note: meeting?.note ?? "",
      customerId: null,
      record: null,
    },
    validate: {
      customerId: (value) =>
        choosesRecord && value === null ? t("meeting.customerRequired") : null,
      title: (value) => (value.trim() === "" ? t("meeting.titleRequired") : null),
      startsAt: (value) => (value === null ? t("meeting.startRequired") : null),
      durationMinutes: (value) =>
        typeof value === "number" && value >= 5 && value <= 1440
          ? null
          : t("meeting.durationRange"),
      attendees: (value) =>
        value.every((email) => EMAIL.test(email)) ? null : t("meeting.emailInvalid"),
    },
  });

  return (
    <FormPanel panel={panel} title={meeting ? t("meeting.edit") : t("meeting.plan")} size="lg">
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          if (values.startsAt === null || typeof values.durationMinutes !== "number") return;
          const fields = {
            type: values.type as MeetingResponseType,
            title: values.title.trim(),
            startsAt: toInstant(values.startsAt, zone),
            durationMinutes: values.durationMinutes,
            place: values.place.trim() || undefined,
            attendees: values.attendees,
            note: values.note.trim() || undefined,
          };
          if (meeting) {
            update.mutate({ id: meeting.id, data: { ...fields, version: meeting.version } });
          } else if (props.subject) {
            create.mutate({ data: { ...props.subject, ...fields } });
          } else if (values.customerId !== null) {
            create.mutate({
              data: { ...recordSubject(values.customerId, values.record), ...fields },
            });
          }
        })}
      >
        <Stack gap="sm">
          {choosesRecord && (
            <MeetingRecordPicker
              customerId={form.values.customerId}
              onCustomerChange={(value) => {
                form.setFieldValue("customerId", value);
              }}
              record={form.values.record}
              onRecordChange={(value) => {
                form.setFieldValue("record", value);
              }}
              customerError={
                form.errors.customerId !== undefined && (
                  <Text c="red" size="xs" mt={4}>
                    {form.errors.customerId}
                  </Text>
                )
              }
            />
          )}
          <Select
            label={t("meeting.type")}
            allowDeselect={false}
            data={Object.values(MeetingResponseType).map((type) => ({
              value: type,
              label: t(`meeting.types.${type}`),
            }))}
            {...form.getInputProps("type")}
          />
          <TextInput
            label={t("meeting.titleLabel")}
            required
            maxLength={300}
            data-autofocus
            {...form.getInputProps("title")}
          />
          <Group grow align="flex-start">
            <DateTimePicker
              label={t("meeting.starts")}
              required
              valueFormat="DD/MM/YYYY HH:mm"
              {...form.getInputProps("startsAt")}
            />
            <NumberInput
              label={t("meeting.duration")}
              min={5}
              max={1440}
              allowDecimal={false}
              suffix={t("meeting.minutesUnit")}
              {...form.getInputProps("durationMinutes")}
            />
          </Group>
          <TextInput label={t("meeting.place")} maxLength={500} {...form.getInputProps("place")} />
          <TagsInput
            label={t("meeting.attendees")}
            description={t("meeting.attendeesHint")}
            {...form.getInputProps("attendees")}
          />
          <Textarea
            label={t("meeting.note")}
            autosize
            minRows={2}
            maxLength={5000}
            {...form.getInputProps("note")}
          />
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

/** What came out of a meeting: saved as an activity on the record, and the meeting is done. */
export function MeetingResultModal(props: { meeting: MeetingResponse; onClose: () => void }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const save = useSaveMeetingResult({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("meeting.resultSaved") });
        void refreshWork(queryClient);
        props.onClose();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const form = useForm({
    initialValues: { content: "" },
    validate: { content: (value) => (value.trim() === "" ? t("activity.contentRequired") : null) },
  });
  return (
    <Modal
      opened
      onClose={props.onClose}
      title={t("meeting.resultTitle", { title: props.meeting.title })}
    >
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          save.mutate({
            id: props.meeting.id,
            data: { content: values.content.trim(), version: props.meeting.version },
          });
        })}
      >
        <Stack gap="sm">
          <Textarea
            label={t("meeting.result")}
            description={t("meeting.resultHint")}
            required
            autosize
            minRows={4}
            maxLength={10000}
            data-autofocus
            {...form.getInputProps("content")}
          />
          <Group justify="flex-end">
            <Button variant="default" onClick={props.onClose}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" loading={save.isPending}>
              {t("meeting.saveResult")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}
