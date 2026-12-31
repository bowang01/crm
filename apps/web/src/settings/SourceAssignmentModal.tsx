import { Alert, Button, Group, Modal, SegmentedControl, Select, Stack, Text } from "@mantine/core";
import { notifications } from "@mantine/notifications";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useListEnquiryTypes } from "../api/generated/endpoints/enquiry-type-controller/enquiry-type-controller";
import { useChangeLeadSourceAssignment } from "../api/generated/endpoints/lead-source-controller/lead-source-controller";
import type { ChangeAssignmentRequestAssignMode, LeadSourceResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { MemberSelect } from "../customers/MemberSelect";
import { useSelectState } from "../customers/selectState";

const MODES: ChangeAssignmentRequestAssignMode[] = ["MANUAL", "AUTO"];

/**
 * How the pool enquiries of a website or platform source are assigned: they wait in the pool, or each one becomes
 * a lead of a chosen member at once. The optional default enquiry type goes to leads of enquiries that name none.
 */
export function SourceAssignmentModal(props: {
  source: LeadSourceResponse;
  onClose: () => void;
  onSaved: () => void;
}) {
  const { t } = useTranslation();
  const { source } = props;
  const selectState = useSelectState();
  const [mode, setMode] = useState<ChangeAssignmentRequestAssignMode>(source.assignMode);
  const [memberId, setMemberId] = useState<string | null>(source.assignToUserId ?? null);
  const [typeId, setTypeId] = useState<string | null>(source.defaultEnquiryTypeId ?? null);
  const [tried, setTried] = useState(false);
  const types = useListEnquiryTypes({ active: true, pageSize: 100 });
  const save = useChangeLeadSourceAssignment({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("sources.saved") });
        props.onSaved();
        props.onClose();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const auto = mode === "AUTO";
  const missingMember = auto && memberId === null;

  return (
    <Modal opened onClose={props.onClose} title={t("sources.assignTitle", { name: source.name })}>
      <form
        noValidate
        onSubmit={(event) => {
          event.preventDefault();
          setTried(true);
          if (missingMember) return;
          save.mutate({
            id: source.id,
            data: {
              assignMode: mode,
              ...(auto && memberId !== null ? { assignToUserId: memberId } : {}),
              ...(typeId !== null ? { defaultEnquiryTypeId: typeId } : {}),
              version: source.version,
            },
          });
        }}
      >
        <Stack>
          <SegmentedControl
            fullWidth
            value={mode}
            onChange={(value) => {
              const chosen = MODES.find((option) => option === value);
              if (chosen) setMode(chosen);
            }}
            data={MODES.map((value) => ({ value, label: t(`sources.assignModes.${value}`) }))}
          />
          <Text size="sm" c="dimmed">
            {t(`sources.assignHints.${mode}`)}
          </Text>
          {auto && (
            <MemberSelect
              label={t("sources.assignTo")}
              value={memberId}
              onChange={setMemberId}
              {...(tried && missingMember ? { description: t("sources.assignToRequired") } : {})}
            />
          )}
          <Select
            label={t("sources.defaultType")}
            description={t("sources.defaultTypeHint")}
            clearable
            value={typeId}
            onChange={setTypeId}
            data={(types.data?.items ?? []).map((type) => ({ value: type.id, label: type.name }))}
            {...selectState(types)}
          />
          {tried && missingMember && <Alert color="red">{t("sources.assignIncomplete")}</Alert>}
          <Group justify="flex-end">
            <Button variant="default" onClick={props.onClose}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" loading={save.isPending}>
              {t("common.save")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}
