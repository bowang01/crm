import { Button, Group, Modal, Stack, TextInput, Textarea } from "@mantine/core";
import { DateTimePicker } from "@mantine/dates";
import { useForm } from "@mantine/form";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import dayjs from "dayjs";
import { useTranslation } from "react-i18next";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import {
  useCreateTask,
  useUpdateTask,
} from "../api/generated/endpoints/task-controller/task-controller";
import type { TaskResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { MemberSelect } from "../customers/MemberSelect";
import { DateField } from "../shared/DateField";
import { HintLabel } from "../shared/ui/HintLabel";
import { type WorkSubject, refreshWork } from "./workCache";

/** Adds a task to a record, or changes one the member may change. The assignee defaults to the member. */
export function TaskModal(props: {
  subject?: WorkSubject;
  task?: TaskResponse;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const me = useGetSession().data?.user;
  const { task } = props;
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
  const create = useCreateTask({ mutation: done });
  const update = useUpdateTask({ mutation: done });
  const form = useForm<{
    title: string;
    description: string;
    dueDate: string | null;
    remindAt: string | null;
    assigneeId: string | null;
  }>({
    initialValues: {
      title: task?.title ?? "",
      description: task?.description ?? "",
      dueDate: task?.dueDate ?? null,
      remindAt: task?.remindAt ? dayjs(task.remindAt).format("YYYY-MM-DD HH:mm:ss") : null,
      assigneeId: task?.assignee?.id ?? me?.id ?? null,
    },
    validate: {
      title: (value) => (value.trim() === "" ? t("task.titleRequired") : null),
      assigneeId: (value) => (value === null ? t("task.assigneeRequired") : null),
    },
  });

  return (
    <Modal opened onClose={props.onClose} title={task ? t("task.edit") : t("task.add")} size="lg">
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          if (values.assigneeId === null) return;
          const fields = {
            title: values.title.trim(),
            description: values.description.trim() || undefined,
            dueDate: values.dueDate ?? undefined,
            remindAt: values.remindAt ? dayjs(values.remindAt).toISOString() : undefined,
          };
          if (task) {
            update.mutate({
              id: task.id,
              data: { ...fields, assigneeId: values.assigneeId, version: task.version },
            });
          } else if (props.subject) {
            create.mutate({
              data: { ...props.subject, ...fields, assigneeId: values.assigneeId },
            });
          }
        })}
      >
        <Stack gap="sm">
          <TextInput
            label={t("task.title")}
            required
            maxLength={300}
            data-autofocus
            {...form.getInputProps("title")}
          />
          <Textarea
            label={t("task.description")}
            autosize
            minRows={2}
            maxLength={5000}
            {...form.getInputProps("description")}
          />
          <Group grow align="flex-start">
            <DateField label={t("task.dueDate")} {...form.getInputProps("dueDate")} />
            <DateTimePicker
              label={<HintLabel label={t("task.remindAt")} hint={t("task.remindHint")} />}
              clearable
              valueFormat="DD/MM/YYYY h:mm A"
              {...form.getInputProps("remindAt")}
            />
          </Group>
          <Group grow align="flex-start">
            <MemberSelect
              label={t("task.assignee")}
              reach="CREATE"
              meLabel={(name) => t("customer.me", { name })}
              value={form.values.assigneeId}
              onChange={(value) => {
                form.setFieldValue("assigneeId", value);
              }}
            />
          </Group>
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
