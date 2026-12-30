import {
  Alert,
  Anchor,
  Button,
  Card,
  Group,
  Loader,
  Select,
  SimpleGrid,
  Stack,
  Text,
  Title,
} from "@mantine/core";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, CircleCheck, Pencil } from "lucide-react";
import { type ReactNode, useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, useParams } from "react-router";
import { useListStages } from "../api/generated/endpoints/lifecycle-stage-controller/lifecycle-stage-controller";
import {
  useChangeProjectStage,
  useGetProject,
} from "../api/generated/endpoints/project-controller/project-controller";
import type { ProjectResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useSelectState } from "../customers/selectState";
import { useFormatDate, useFormatDay, useFormatMoney } from "../shared/format";
import { ProjectActionRail } from "./ProjectActionRail";
import { EditProjectModal } from "./ProjectModals";
import { refreshProjects } from "./projectCache";
import { InvoicesPanel } from "../invoices/InvoicesPanel";
import { ChecklistPanel } from "../checklists/ChecklistPanel";
import { ReviewPanel } from "../reviews/ReviewPanel";
import classes from "../work/RecordActionRail.module.css";
import { FilesPanel } from "../work/FilesPanel";
import { TasksAndMeetings } from "../work/RecordWork";
import { ProjectStageBadge } from "./ProjectStageBadge";

/** One project: what the work is, for whom, and its status, which can be changed to any other. */
export function ProjectDetailPage() {
  const { t } = useTranslation();
  const { id = "" } = useParams();
  const project = useGetProject(id);
  const [editing, setEditing] = useState(false);

  const back = (
    <Anchor component={Link} to="/projects" size="sm">
      <Group gap={4}>
        <ArrowLeft size={14} />
        {t("project.back")}
      </Group>
    </Anchor>
  );
  if (project.isPending) {
    return <Loader size="sm" aria-label={t("common.loading")} />;
  }
  if (project.isError) {
    return (
      <Stack>
        {back}
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(project.error))}
            <Button size="xs" variant="default" onClick={() => void project.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      </Stack>
    );
  }
  const data = project.data;

  return (
    <Stack gap="lg">
      {back}
      <Group justify="space-between" align="flex-start">
        <div>
          <Group gap="sm">
            <Title order={2}>{data.name}</Title>
            <ProjectStageBadge stage={data.stage} />
          </Group>
          {data.customer && <Text c="dimmed">{data.customer.name}</Text>}
        </div>
        <Group gap="xs" align="flex-end">
          <StageSelect project={data} />
          <Button
            variant="default"
            leftSection={<Pencil size={16} />}
            onClick={() => {
              setEditing(true);
            }}
          >
            {t("common.edit")}
          </Button>
        </Group>
      </Group>
      <div className={classes.layout}>
        <ProjectActionRail project={data} />
        <Stack gap="lg" className={classes.content}>
          <CompletedBanner project={data} />
          <Details project={data} />
          <ChecklistPanel projectId={data.id} />
          <TasksAndMeetings subject={{ projectId: data.id }} readOnly />
          <SimpleGrid cols={{ base: 1, md: 2 }}>
            <CustomerCard project={data} />
            <ReviewPanel projectId={data.id} />
          </SimpleGrid>
          <InvoicesPanel project={data} />
          {/* Beside the rail: no upload button, the rail has it */}
          <FilesPanel subject={{ projectId: data.id }} readOnly />
        </Stack>
      </div>
      {editing && (
        <EditProjectModal
          project={data}
          onClose={() => {
            setEditing(false);
          }}
        />
      )}
    </Stack>
  );
}

/** Any status can be chosen, in either direction. */
function StageSelect({ project }: { project: ProjectResponse }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const stages = useListStages({ kind: "PROJECT" });
  const selectState = useSelectState();
  const change = useChangeProjectStage({
    mutation: {
      onSuccess: (changed) => {
        notifications.show({
          color: "green",
          message: t("project.moved", { stage: changed.stage.name }),
        });
        void refreshProjects(queryClient);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  return (
    <Select
      w={200}
      label={t("project.stage")}
      allowDeselect={false}
      value={project.stage.id}
      disabled={change.isPending}
      data={(stages.data ?? []).map((stage) => ({ value: stage.id, label: stage.name }))}
      {...selectState(stages)}
      onChange={(stageId) => {
        if (stageId !== null && stageId !== project.stage.id) {
          change.mutate({ id: project.id, data: { stageId, version: project.version } });
        }
      }}
    />
  );
}

function CompletedBanner({ project }: { project: ProjectResponse }) {
  const { t } = useTranslation();
  const formatDate = useFormatDate();
  if (!project.completedAt) {
    return null;
  }
  return (
    <Alert
      color="teal"
      icon={<CircleCheck size={18} />}
      title={t("project.completedBanner", { date: formatDate(project.completedAt) })}
    />
  );
}

function Details({ project }: { project: ProjectResponse }) {
  const { t } = useTranslation();
  const formatMoney = useFormatMoney();
  const formatDay = useFormatDay();
  const formatDate = useFormatDate();
  const items: [string, ReactNode][] = [
    [t("project.amount"), project.amount === undefined ? undefined : formatMoney(project.amount)],
    [t("project.startDate"), project.startDate && formatDay(project.startDate)],
    [t("project.dueDate"), project.dueDate && formatDay(project.dueDate)],
    [t("project.owner"), project.owner?.name],
    [t("project.enquiryType"), project.enquiryType?.name],
    [t("project.siteAddress"), project.siteAddress],
    [t("project.created"), formatDate(project.createdAt)],
  ];
  return (
    <Card withBorder padding="lg">
      <Title order={4} mb="md">
        {t("project.details")}
      </Title>
      <SimpleGrid cols={{ base: 1, sm: 2, lg: 4 }} spacing="md" verticalSpacing="sm">
        {items.map(([label, value]) => (
          <div key={label}>
            <Text size="xs" c="dimmed">
              {label}
            </Text>
            <Text size="sm" component="div">
              {value || "—"}
            </Text>
          </div>
        ))}
      </SimpleGrid>
      {project.description && (
        <Stack gap={2} mt="md">
          <Text size="xs" c="dimmed">
            {t("project.description")}
          </Text>
          <Text size="sm" style={{ whiteSpace: "pre-wrap" }}>
            {project.description}
          </Text>
        </Stack>
      )}
    </Card>
  );
}

/** The customer, and the lead the project was won from. */
function CustomerCard({ project }: { project: ProjectResponse }) {
  const { t } = useTranslation();
  const { customer, leadId } = project;
  return (
    <Card withBorder padding="lg">
      <Title order={4} mb="md">
        {t("project.customer")}
      </Title>
      <Stack gap="xs">
        {customer ? (
          customer.mayOpen ? (
            <Anchor component={Link} to={`/customers/${customer.id}`} size="sm">
              {customer.name}
            </Anchor>
          ) : (
            <Text size="sm">{customer.name}</Text>
          )
        ) : (
          <Text size="sm" c="dimmed">
            {t("project.customerDeleted")}
          </Text>
        )}
        {leadId && (
          <Anchor component={Link} to={`/leads/${leadId}`} size="sm">
            {t("project.fromLead")}
          </Anchor>
        )}
      </Stack>
    </Card>
  );
}
