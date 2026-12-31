import {
  Alert,
  Button,
  Group,
  Modal,
  Select,
  SimpleGrid,
  Stack,
  Text,
  TextInput,
  Textarea,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { Info } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { FormPanel } from "../shared/ui/FormPanel";
import { useFormPanel } from "../shared/ui/useFormPanel";
import { useNavigate } from "react-router";
import { useListEnquiryTypes } from "../api/generated/endpoints/enquiry-type-controller/enquiry-type-controller";
import {
  getGetLeadQueryKey,
  useChangeLeadStage,
  useCorrectLeadStage,
  useHandOverLead,
  useUpdateLead,
} from "../api/generated/endpoints/lead-controller/lead-controller";
import type { LeadResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { MemberSelect } from "../customers/MemberSelect";
import { useSelectState } from "../customers/selectState";
import { DateField } from "../shared/DateField";
import { refreshWork } from "../work/workCache";
import { refreshLeads } from "./leadCache";
import { isClosed, type StageLike } from "./leadStages";
import { useMaySeeLead } from "./useMaySeeLead";

interface ModalProps {
  lead: LeadResponse;
  onClose: () => void;
}

function useLeadMutationHandlers(onClose: () => void, message: (lead: LeadResponse) => string) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  return {
    mutation: {
      onSuccess: (lead: LeadResponse) => {
        notifications.show({ color: "green", message: message(lead) });
        void refreshLeads(queryClient);
        onClose();
      },
      onError: (error: unknown) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  };
}

/** The job details of an open lead; the person stays as given. */
export function EditLeadModal({ lead, onClose }: ModalProps) {
  const { t } = useTranslation();
  const enquiryTypes = useListEnquiryTypes({ active: true, pageSize: 100 });
  const selectState = useSelectState();
  const update = useUpdateLead(useLeadMutationHandlers(onClose, () => t("lead.saved")));
  const form = useForm({
    initialValues: {
      name: lead.name,
      enquiryTypeId: lead.enquiryType?.id ?? null,
      description: lead.description ?? "",
      siteAddress: lead.siteAddress ?? "",
      wantedDate: lead.wantedDate ?? null,
      expectedCloseDate: lead.expectedCloseDate ?? null,
    },
    validate: {
      name: (value) => (value.trim() === "" ? t("lead.nameRequired") : null),
    },
  });
  // A hidden enquiry type stays on a lead that has it
  const typeOptions = (enquiryTypes.data?.items ?? []).map((type) => ({
    value: type.id,
    label: type.name,
  }));
  if (lead.enquiryType && !typeOptions.some((type) => type.value === lead.enquiryType?.id)) {
    typeOptions.push({ value: lead.enquiryType.id, label: lead.enquiryType.name });
  }

  return (
    <Modal opened onClose={onClose} title={t("lead.edit")} size="lg">
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          update.mutate({
            id: lead.id,
            data: {
              name: values.name.trim(),
              // Left out: the lead has no enquiry type
              ...(values.enquiryTypeId === null ? {} : { enquiryTypeId: values.enquiryTypeId }),
              description: values.description.trim() || undefined,
              siteAddress: values.siteAddress.trim() || undefined,
              wantedDate: values.wantedDate ?? undefined,
              expectedCloseDate: values.expectedCloseDate ?? undefined,
              version: lead.version,
            },
          });
        })}
      >
        <Stack gap="sm">
          <TextInput
            label={t("lead.name")}
            required
            maxLength={200}
            data-autofocus
            {...form.getInputProps("name")}
          />
          <SimpleGrid cols={{ base: 1, sm: 2 }}>
            <Select
              label={t("lead.enquiryType")}
              clearable
              data={typeOptions}
              {...selectState(enquiryTypes)}
              {...form.getInputProps("enquiryTypeId")}
            />
            <TextInput
              label={t("lead.siteAddress")}
              maxLength={500}
              {...form.getInputProps("siteAddress")}
            />
            <DateField label={t("lead.wantedDate")} {...form.getInputProps("wantedDate")} />
            <DateField label={t("lead.closeDate")} {...form.getInputProps("expectedCloseDate")} />
          </SimpleGrid>
          <Textarea
            label={t("lead.description")}
            autosize
            minRows={4}
            maxLength={4000}
            {...form.getInputProps("description")}
          />
          <Group justify="flex-end">
            <Button variant="default" onClick={onClose}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" loading={update.isPending}>
              {t("common.save")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}

/** Closes the lead as Lost (with a quote) or Disqualified (without), with a reason. */
export function CloseLeadModal({
  lead,
  stage,
  onClose,
}: ModalProps & { stage: StageLike & { outcome?: string } }) {
  const { t } = useTranslation();
  const lost = stage.outcome === "LOST";
  const change = useChangeLeadStage(
    useLeadMutationHandlers(onClose, (changed) => t("lead.moved", { stage: changed.stage.name })),
  );
  const form = useForm({
    initialValues: { reason: "" },
    validate: { reason: (value) => (value.trim() === "" ? t("lead.reasonRequired") : null) },
  });
  return (
    <Modal opened onClose={onClose} title={lost ? t("lead.lostTitle") : t("lead.disqualifyTitle")}>
      <form
        noValidate
        onSubmit={form.onSubmit(({ reason }) => {
          change.mutate({
            id: lead.id,
            data: { stageId: stage.id, reason: reason.trim(), version: lead.version },
          });
        })}
      >
        <Stack gap="sm">
          <Text size="sm">{lost ? t("lead.lostText") : t("lead.disqualifyText")}</Text>
          <Textarea
            label={t("lead.reason")}
            required
            data-autofocus
            rows={3}
            maxLength={500}
            {...form.getInputProps("reason")}
          />
          <Group justify="flex-end">
            <Button variant="default" onClick={onClose}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" color="red" loading={change.isPending}>
              {lost ? t("lead.markLost") : t("lead.disqualify")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}

/** Any other stage, also reopening; for roles with the switch "correct". */
export function CorrectStageModal({
  lead,
  targets,
  onClose,
}: ModalProps & { targets: StageLike[] }) {
  const { t } = useTranslation();
  const correct = useCorrectLeadStage(
    useLeadMutationHandlers(onClose, (changed) =>
      t("lead.corrected", { stage: changed.stage.name }),
    ),
  );
  const form = useForm({
    initialValues: { stageId: null as string | null, reason: "" },
    validate: {
      stageId: (value) => (value === null ? t("lead.stage") : null),
      reason: (value, values) => {
        const target = targets.find((stage) => stage.id === values.stageId);
        return target && isClosed(target) && value.trim() === "" ? t("lead.reasonRequired") : null;
      },
    },
  });
  const target = targets.find((stage) => stage.id === form.values.stageId);

  return (
    <Modal opened onClose={onClose} title={t("lead.correct")}>
      <form
        noValidate
        onSubmit={form.onSubmit(({ stageId, reason }) => {
          if (stageId === null) {
            return;
          }
          correct.mutate({
            id: lead.id,
            data: {
              stageId,
              reason: target && isClosed(target) ? reason.trim() : undefined,
              version: lead.version,
            },
          });
        })}
      >
        <Stack gap="sm">
          <Text size="sm">{t("lead.correctText")}</Text>
          <Select
            label={t("lead.stage")}
            required
            data-autofocus
            data={targets.map((stage) => ({ value: stage.id, label: stage.name }))}
            {...form.getInputProps("stageId")}
          />
          {target && isClosed(target) && (
            <Textarea
              label={t("lead.reason")}
              required
              rows={3}
              maxLength={500}
              {...form.getInputProps("reason")}
            />
          )}
          {isClosed(lead.stage) && target && !isClosed(target) && (
            <Alert icon={<Info size={18} />}>{t("lead.reopenText")}</Alert>
          )}
          <Group justify="flex-end">
            <Button variant="default" onClick={onClose}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" loading={correct.isPending}>
              {t("lead.correct")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}

/**
 * Gives an open lead to another member within the role's "hand over to" reach. When the member can no
 * longer open it, they go back to the list.
 */
export function HandOverLeadModal({ lead, onClose }: ModalProps) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const maySee = useMaySeeLead();
  const [toUserId, setToUserId] = useState<string | null>(null);
  const [note, setNote] = useState("");
  const { close, panel } = useFormPanel(onClose);
  const handOver = useHandOverLead({
    mutation: {
      onSuccess: (changed) => {
        close();
        notifications.show({
          color: "green",
          message: t("lead.handedOverTo", { name: changed.owner?.name ?? "" }),
        });
        if (maySee(changed)) {
          queryClient.setQueryData(getGetLeadQueryKey(changed.id), changed);
        } else {
          void navigate("/leads");
          queryClient.removeQueries({ queryKey: getGetLeadQueryKey(changed.id), exact: true });
        }
        void refreshLeads(queryClient);
        void refreshWork(queryClient);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const sameOwner = toUserId !== null && toUserId === lead.owner?.id;

  return (
    <FormPanel panel={panel} title={t("lead.handOverTitle", { name: lead.name })}>
      <form
        onSubmit={(event) => {
          event.preventDefault();
          if (toUserId !== null && !sameOwner) {
            handOver.mutate({
              id: lead.id,
              data: { toUserId, note: note.trim() || undefined, version: lead.version },
            });
          }
        }}
      >
        <Stack>
          {lead.owner && (
            <Text size="sm" c="dimmed">
              {t("lead.handOverText", { name: lead.owner.name })}
            </Text>
          )}
          <MemberSelect
            label={t("lead.handOverTo")}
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
              {t("lead.alreadyOwner")}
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
              {t("lead.handOver")}
            </Button>
          </Group>
        </Stack>
      </form>
    </FormPanel>
  );
}
