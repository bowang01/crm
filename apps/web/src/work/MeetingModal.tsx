import {
  Button,
  Group,
  Modal,
  NumberInput,
  Select,
  Stack,
  TagsInput,
  TextInput,
  Textarea,
} from "@mantine/core";
import { DateTimePicker } from "@mantine/dates";
import { useForm } from "@mantine/form";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import dayjs from "dayjs";
import { useTranslation } from "react-i18next";
import {
  useCreateMeeting,
  useSaveMeetingResult,
  useUpdateMeeting,
} from "../api/generated/endpoints/meeting-controller/meeting-controller";
import type { MeetingResponse } from "../api/generated/model";
import { MeetingResponseType } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { type WorkSubject, refreshWork } from "./workCache";

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

/** Plans a meeting on a record, or changes a planned one. Times are the ones on the member's clock. */
export function MeetingModal(props: {
  subject?: WorkSubject;
  meeting?: MeetingResponse;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const { meeting } = props;
  const done = {
    onSuccess: () => {
      notifications.show({ color: "green", message: t("common.saved") });
      void refreshWork(queryClient);
      props.onClose();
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
  }>({
    initialValues: {
      type: meeting?.type ?? MeetingResponseType.SITE,
      title: meeting?.title ?? "",
      startsAt: meeting ? dayjs(meeting.startsAt).format("YYYY-MM-DD HH:mm:ss") : null,
      durationMinutes: meeting?.durationMinutes ?? 60,
      place: meeting?.place ?? "",
      attendees: meeting?.attendees ?? [],
      note: meeting?.note ?? "",
    },
    validate: {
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
    <Modal
      opened
      onClose={props.onClose}
      title={meeting ? t("meeting.edit") : t("meeting.plan")}
      size="lg"
    >
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          if (values.startsAt === null || typeof values.durationMinutes !== "number") return;
          const fields = {
            type: values.type as MeetingResponseType,
            title: values.title.trim(),
            startsAt: dayjs(values.startsAt).toISOString(),
            durationMinutes: values.durationMinutes,
            place: values.place.trim() || undefined,
            attendees: values.attendees,
            note: values.note.trim() || undefined,
          };
          if (meeting) {
            update.mutate({ id: meeting.id, data: { ...fields, version: meeting.version } });
          } else if (props.subject) {
            create.mutate({ data: { ...props.subject, ...fields } });
          }
        })}
      >
        <Stack gap="sm">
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
