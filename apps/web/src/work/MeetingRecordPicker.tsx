import { Loader, Select, Stack } from "@mantine/core";
import { useTranslation } from "react-i18next";
import { useListLeads } from "../api/generated/endpoints/lead-controller/lead-controller";
import { useListProjects } from "../api/generated/endpoints/project-controller/project-controller";
import { ListLeadsState, ListProjectsState } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { CustomerSelect } from "../leads/CustomerSelect";

const PAGE_SIZE = 100;

/**
 * Chooses the record a meeting planned from the calendar is on: a customer, required, and then
 * optionally one of its open leads or unfinished projects ("lead:id", "project:id").
 */
export function MeetingRecordPicker(props: {
  customerId: string | null;
  onCustomerChange: (value: string | null) => void;
  record: string | null;
  onRecordChange: (value: string | null) => void;
  customerError?: React.ReactNode;
}) {
  const { t } = useTranslation();
  const customerId = props.customerId ?? undefined;
  const enabled = customerId !== undefined;
  const leads = useListLeads(
    { customerId, state: ListLeadsState.OPEN, pageSize: PAGE_SIZE },
    { query: { enabled } },
  );
  const projects = useListProjects(
    { customerId, state: ListProjectsState.UNFINISHED, pageSize: PAGE_SIZE },
    { query: { enabled } },
  );
  const leadItems = (leads.data?.items ?? []).map((lead) => ({
    value: `lead:${lead.id}`,
    label: lead.name,
  }));
  const projectItems = (projects.data?.items ?? []).map((project) => ({
    value: `project:${project.id}`,
    label: project.name,
  }));
  const loading = enabled && (leads.isPending || projects.isPending);
  const failed = leads.error ?? projects.error ?? null;
  const data = [
    ...(leadItems.length > 0 ? [{ group: t("meeting.leads"), items: leadItems }] : []),
    ...(projectItems.length > 0 ? [{ group: t("meeting.projects"), items: projectItems }] : []),
  ];

  return (
    <Stack gap="sm">
      <div>
        <CustomerSelect
          label={t("meeting.customer")}
          placeholder={t("meeting.chooseCustomer")}
          value={props.customerId}
          onChange={(value) => {
            props.onCustomerChange(value);
            // A lead or project of another customer no longer fits
            props.onRecordChange(null);
          }}
        />
        {props.customerError}
      </div>
      <Select
        label={t("meeting.record")}
        description={t("meeting.recordHint")}
        placeholder={t("meeting.recordPlaceholder")}
        clearable
        rightSection={loading ? <Loader size="xs" aria-label={t("common.loading")} /> : undefined}
        error={failed === null ? undefined : t(apiErrorKey(failed))}
        disabled={!enabled || loading || data.length === 0}
        value={props.record}
        onChange={props.onRecordChange}
        data={data}
      />
    </Stack>
  );
}
