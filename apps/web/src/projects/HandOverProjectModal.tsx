import { Button, Group, Stack, Text, Textarea } from "@mantine/core";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { FormPanel } from "../shared/ui/FormPanel";
import { useFormPanel } from "../shared/ui/useFormPanel";
import { useNavigate } from "react-router";
import {
  getGetProjectQueryKey,
  useHandOverProject,
} from "../api/generated/endpoints/project-controller/project-controller";
import type { ProjectResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { MemberSelect } from "../customers/MemberSelect";
import { useMaySeeLead } from "../leads/useMaySeeLead";
import { refreshWork } from "../work/workCache";
import { refreshProjects } from "./projectCache";

/** Gives the project to another member, with a note. Open tasks and planned meetings move along. */
export function HandOverProjectModal({
  project,
  onClose,
}: {
  project: ProjectResponse;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const maySee = useMaySeeLead();
  const [toUserId, setToUserId] = useState<string | null>(null);
  const [note, setNote] = useState("");
  const { close, panel } = useFormPanel(onClose);
  const handOver = useHandOverProject({
    mutation: {
      onSuccess: (changed) => {
        close();
        notifications.show({
          color: "green",
          message: t("project.handedOverTo", { name: changed.owner?.name ?? "" }),
        });
        if (maySee(changed)) {
          queryClient.setQueryData(getGetProjectQueryKey(changed.id), changed);
        } else {
          void navigate("/projects");
          queryClient.removeQueries({ queryKey: getGetProjectQueryKey(changed.id), exact: true });
        }
        void refreshProjects(queryClient);
        void refreshWork(queryClient);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const sameOwner = toUserId !== null && toUserId === project.owner?.id;

  return (
    <FormPanel panel={panel} title={t("project.handOverTitle", { name: project.name })}>
      <form
        onSubmit={(event) => {
          event.preventDefault();
          if (toUserId !== null && !sameOwner) {
            handOver.mutate({
              id: project.id,
              data: { toUserId, note: note.trim() || undefined, version: project.version },
            });
          }
        }}
      >
        <Stack>
          {project.owner && (
            <Text size="sm" c="dimmed">
              {t("project.handOverText", { name: project.owner.name })}
            </Text>
          )}
          <MemberSelect
            label={t("project.handOverTo")}
            placeholder={t("customer.chooseMember")}
            reach="HAND_OVER"
            value={toUserId}
            onChange={setToUserId}
            meLabel={(name) => t("customer.me", { name })}
          />
          <Textarea
            label={t("common.handOverNote")}
            description={t("common.handOverNoteHint")}
            autosize
            minRows={2}
            maxLength={2000}
            value={note}
            onChange={(event) => {
              setNote(event.currentTarget.value);
            }}
          />
          {sameOwner && (
            <Text size="sm" c="red">
              {t("project.alreadyOwner")}
            </Text>
          )}
          <Group justify="flex-end">
            <Button variant="default" onClick={close}>
              {t("common.cancel")}
            </Button>
            <Button
              type="submit"
              loading={handOver.isPending}
              disabled={toUserId === null || sameOwner}
            >
              {t("project.handOver")}
            </Button>
          </Group>
        </Stack>
      </form>
    </FormPanel>
  );
}
