import {
  ActionIcon,
  Alert,
  Anchor,
  Badge,
  Button,
  Card,
  Group,
  Loader,
  Menu,
  SimpleGrid,
  Stack,
  Text,
  Timeline,
  Title,
  Tooltip,
} from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import {
  ArrowLeft,
  CircleCheck,
  CircleX,
  Ellipsis,
  Info,
  Pencil,
  ShieldAlert,
  Trash2,
  Trophy,
  Undo2,
  UserRoundPen,
} from "lucide-react";
import { type ReactNode, useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, useNavigate, useParams } from "react-router";
import {
  getGetLeadQueryKey,
  useChangeLeadStage,
  useDeleteLead,
  useGetLead,
  useListLeadStageHistory,
  useMarkLeadPrivacyNotified,
} from "../api/generated/endpoints/lead-controller/lead-controller";
import { useListStages } from "../api/generated/endpoints/lifecycle-stage-controller/lifecycle-stage-controller";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import type { LeadResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { PrivacyPendingBadge } from "../customers/CustomerTags";
import { RecordWork } from "../work/RecordWork";
import { LeadQuotes } from "../quotes/LeadQuotes";
import { QuoteBuilderModal } from "../quotes/QuoteBuilderModal";
import { useFormatDate, useFormatDateTime, useFormatDay, useFormatMoney } from "../shared/format";
import { refreshLeads } from "./leadCache";
import { CloseLeadModal, CorrectStageModal, EditLeadModal, HandOverLeadModal } from "./LeadModals";
import { LeadStageBadge } from "./LeadStageBadge";
import {
  closingOutcome,
  correctionTargets,
  isClosed,
  nextMove,
  type StageLike,
} from "./leadStages";

type Dialog = "edit" | "close" | "correct" | "handOver" | "quote";

/** One lead: what is asked and by whom, its stage with the moves it allows, and its stage history. */
export function LeadDetailPage() {
  const { t } = useTranslation();
  const { id = "" } = useParams();
  const lead = useGetLead(id);
  const stages = useListStages({ kind: "LEAD" });
  const role = useGetSession().data?.currentTenant?.role;
  const [dialog, setDialog] = useState<Dialog>();

  const back = (
    <Anchor component={Link} to="/leads" size="sm">
      <Group gap={4}>
        <ArrowLeft size={14} />
        {t("lead.back")}
      </Group>
    </Anchor>
  );
  if (lead.isPending) {
    return <Loader size="sm" aria-label={t("common.loading")} />;
  }
  if (lead.isError) {
    return (
      <Stack>
        {back}
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(lead.error))}
            <Button size="xs" variant="default" onClick={() => void lead.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      </Stack>
    );
  }
  const data = lead.data;
  const stageList: StageLike[] = stages.data ?? [];
  const closed = isClosed(data.stage);
  const closing = stageList.find((stage) => stage.outcome === closingOutcome(data.hasQuote));
  const mayCorrect = role !== undefined && (role.admin || role.canCorrectStage);
  const targets = correctionTargets(stageList, data.stage.id, data.hasQuote);
  const mayHandOver = role !== undefined && (role.admin || role.handOverScope !== "NONE");
  const mayDelete =
    role !== undefined && (role.admin || role.canDelete) && data.stage.outcome !== "WON";
  const hasMenu = !closed || (mayCorrect && targets.length > 0) || mayDelete;

  return (
    <Stack gap="lg">
      {back}
      <Group justify="space-between" align="flex-start">
        <div>
          <Group gap="sm">
            <Title order={2}>{data.name}</Title>
            <LeadStageBadge stage={data.stage} />
            <PrivacyPendingBadge status={data.privacyNoticeStatus} />
            {data.comeback && (
              <Tooltip label={t(`comeback.${data.comeback}_why`)} multiline w={260}>
                <Badge variant="outline" color={data.comeback === "RETURNED" ? "grape" : "pink"}>
                  {t(`comeback.${data.comeback}`)}
                </Badge>
              </Tooltip>
            )}
          </Group>
          <Text c="dimmed">{[data.personName, data.companyName].filter(Boolean).join(", ")}</Text>
        </div>
        <Group gap="xs">
          {!closed && <NextStageButton lead={data} stages={stageList} />}
          {!closed && (
            <Button
              color="teal"
              variant="light"
              leftSection={<Trophy size={16} />}
              component={Link}
              to={`/leads/${data.id}/win`}
            >
              {t("win.button")}
            </Button>
          )}
          {!closed && closing?.outcome === "LOST" && (
            <Button
              variant="default"
              onClick={() => {
                setDialog("close");
              }}
            >
              {t("lead.markLost")}
            </Button>
          )}
          {!closed && mayHandOver && (
            <Button
              variant="default"
              leftSection={<UserRoundPen size={16} />}
              onClick={() => {
                setDialog("handOver");
              }}
            >
              {t("lead.handOver")}
            </Button>
          )}
          {hasMenu && (
            <Menu position="bottom-end">
              <Menu.Target>
                <ActionIcon variant="default" size="lg" aria-label={t("lead.actions")}>
                  <Ellipsis size={18} />
                </ActionIcon>
              </Menu.Target>
              <Menu.Dropdown>
                {!closed && (
                  <Menu.Item
                    leftSection={<Pencil size={14} />}
                    onClick={() => {
                      setDialog("edit");
                    }}
                  >
                    {t("common.edit")}
                  </Menu.Item>
                )}
                {mayCorrect && targets.length > 0 && (
                  <Menu.Item
                    leftSection={<Undo2 size={14} />}
                    onClick={() => {
                      setDialog("correct");
                    }}
                  >
                    {t("lead.correct")}
                  </Menu.Item>
                )}
                {!closed && closing?.outcome === "DISQUALIFIED" && (
                  <Menu.Item
                    color="red"
                    leftSection={<CircleX size={14} />}
                    onClick={() => {
                      setDialog("close");
                    }}
                  >
                    {t("lead.disqualify")}
                  </Menu.Item>
                )}
                {mayDelete && <DeleteItem lead={data} />}
              </Menu.Dropdown>
            </Menu>
          )}
        </Group>
      </Group>
      <ClosedBanner lead={data} />
      {data.privacyNoticeStatus === "PENDING" && <PrivacyAlert lead={data} />}
      <Details lead={data} />
      <SimpleGrid cols={{ base: 1, md: 2 }}>
        <Person lead={data} />
        <LeadQuotes
          leadId={data.id}
          open={!closed}
          onCreate={() => {
            setDialog("quote");
          }}
        />
      </SimpleGrid>
      <RecordWork subject={{ leadId: data.id }} />
      <History leadId={data.id} />
      {dialog === "quote" && (
        <QuoteBuilderModal
          lead={data}
          onClose={() => {
            setDialog(undefined);
          }}
        />
      )}
      {dialog === "edit" && (
        <EditLeadModal
          lead={data}
          onClose={() => {
            setDialog(undefined);
          }}
        />
      )}
      {dialog === "close" && closing && (
        <CloseLeadModal
          lead={data}
          stage={closing}
          onClose={() => {
            setDialog(undefined);
          }}
        />
      )}
      {dialog === "handOver" && (
        <HandOverLeadModal
          lead={data}
          onClose={() => {
            setDialog(undefined);
          }}
        />
      )}
      {dialog === "correct" && (
        <CorrectStageModal
          lead={data}
          targets={targets}
          onClose={() => {
            setDialog(undefined);
          }}
        />
      )}
    </Stack>
  );
}

/** Delete, for roles with the switch; a won lead stays because its project exists. */
function DeleteItem({ lead }: { lead: LeadResponse }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const remove = useDeleteLead({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("lead.deleted") });
        void navigate("/leads");
        queryClient.removeQueries({ queryKey: getGetLeadQueryKey(lead.id), exact: true });
        void refreshLeads(queryClient);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  return (
    <Menu.Item
      color="red"
      leftSection={<Trash2 size={14} />}
      onClick={() => {
        modals.openConfirmModal({
          title: t("lead.deleteTitle", { name: lead.name }),
          children: <Text size="sm">{t("lead.deleteText")}</Text>,
          labels: { confirm: t("common.delete"), cancel: t("common.cancel") },
          confirmProps: { color: "red" },
          onConfirm: () => {
            remove.mutate({ id: lead.id });
          },
        });
      }}
    >
      {t("common.delete")}
    </Menu.Item>
  );
}

/** Data from somebody else: the person must be told (IPP3A); marking it marks their customer too. */
function PrivacyAlert({ lead }: { lead: LeadResponse }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const mark = useMarkLeadPrivacyNotified({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("privacy.marked") });
        void refreshLeads(queryClient);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  return (
    <Alert color="yellow" icon={<ShieldAlert size={18} />} title={t("privacy.PENDING")}>
      <Group justify="space-between" wrap="nowrap" align="flex-start">
        <Text size="sm">{t("lead.privacyWhy", { name: lead.personName })}</Text>
        <Button
          size="xs"
          variant="white"
          color="yellow"
          loading={mark.isPending}
          onClick={() => {
            mark.mutate({ id: lead.id, data: { version: lead.version } });
          }}
        >
          {t("privacy.mark")}
        </Button>
      </Group>
    </Alert>
  );
}

/** The normal move to the next stage; explains why when there is none or it needs a quote. */
function NextStageButton({ lead, stages }: { lead: LeadResponse; stages: StageLike[] }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const change = useChangeLeadStage({
    mutation: {
      onSuccess: (changed) => {
        notifications.show({
          color: "green",
          message: t("lead.moved", { stage: changed.stage.name }),
        });
        void refreshLeads(queryClient);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  if (stages.length === 0) {
    return null;
  }
  const move = nextMove(stages, lead.stage.id, lead.hasQuote);
  if (move.kind === "move") {
    return (
      <Button
        loading={change.isPending}
        onClick={() => {
          change.mutate({ id: lead.id, data: { stageId: move.stage.id, version: lead.version } });
        }}
      >
        {t("lead.moveTo", { stage: move.stage.name })}
      </Button>
    );
  }
  if (move.kind === "none") {
    // After the last open stage only Won follows, which has its own button
    return null;
  }
  const hint = t("lead.needsQuote", { stage: move.stage.name });
  return (
    <Tooltip label={hint} multiline w={260}>
      <Button data-disabled aria-disabled>
        {t("lead.moveTo", { stage: move.stage.name })}
      </Button>
    </Tooltip>
  );
}

function ClosedBanner({ lead }: { lead: LeadResponse }) {
  const { t } = useTranslation();
  const formatDate = useFormatDate();
  switch (lead.stage.outcome) {
    case "WON":
      return (
        <Alert
          color="teal"
          icon={<CircleCheck size={18} />}
          title={t("lead.wonBanner", { date: lead.closedAt ? formatDate(lead.closedAt) : "" })}
        >
          {lead.project && t("win.projectLine", { name: lead.project.name })}
        </Alert>
      );
    case "LOST":
      return (
        <Alert color="red" icon={<CircleX size={18} />} title={t("lead.lostBanner")}>
          {lead.closedReason}
        </Alert>
      );
    case "DISQUALIFIED":
      return (
        <Alert color="gray" icon={<Info size={18} />} title={t("lead.disqualifiedBanner")}>
          {lead.closedReason}
        </Alert>
      );
    default:
      return null;
  }
}

function Details({ lead }: { lead: LeadResponse }) {
  const { t } = useTranslation();
  const formatMoney = useFormatMoney();
  const formatDay = useFormatDay();
  const formatDate = useFormatDate();
  const items: [string, ReactNode][] = [
    [t("lead.amount"), lead.amount === undefined ? undefined : formatMoney(lead.amount)],
    [t("lead.closeDate"), lead.expectedCloseDate && formatDay(lead.expectedCloseDate)],
    [t("lead.wantedDate"), lead.wantedDate && formatDay(lead.wantedDate)],
    [t("lead.owner"), lead.owner?.name],
    [t("lead.enquiryType"), lead.enquiryType?.name],
    [t("lead.siteAddress"), lead.siteAddress],
    [t("lead.source"), [lead.source?.name, lead.sourceDetail].filter(Boolean).join(", ")],
    [t("lead.created"), formatDate(lead.createdAt)],
  ];
  return (
    <Card withBorder radius="md" padding="lg">
      <Title order={4} mb="md">
        {t("lead.details")}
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
      {lead.description && (
        <Stack gap={2} mt="md">
          <Text size="xs" c="dimmed">
            {t("lead.description")}
          </Text>
          <Text size="sm" style={{ whiteSpace: "pre-wrap" }}>
            {lead.description}
          </Text>
        </Stack>
      )}
    </Card>
  );
}

/** The person as given on the lead, and the customer it belongs to. */
function Person({ lead }: { lead: LeadResponse }) {
  const { t } = useTranslation();
  const formatDate = useFormatDate();
  const privacy =
    lead.privacyNoticeStatus === "NOTIFIED" && lead.privacyNotifiedAt
      ? t("privacy.notifiedOn", { date: formatDate(lead.privacyNotifiedAt) })
      : t(`privacy.${lead.privacyNoticeStatus}`);
  const customer =
    lead.customer === undefined ? (
      t("lead.customerDeleted")
    ) : lead.customer.mayOpen ? (
      <Anchor component={Link} to={`/customers/${lead.customer.id}`}>
        {lead.customer.name}
      </Anchor>
    ) : (
      lead.customer.name
    );
  const items: [string, ReactNode][] = [
    [t("lead.personName"), lead.personName],
    [t("lead.jobTitle"), lead.jobTitle],
    [t("lead.company"), lead.companyName],
    [t("lead.phone"), lead.phone && <Anchor href={`tel:${lead.phone}`}>{lead.phone}</Anchor>],
    [t("lead.email"), lead.email && <Anchor href={`mailto:${lead.email}`}>{lead.email}</Anchor>],
    [t("lead.customerLink"), customer],
    [t("privacy.label"), privacy],
  ];
  return (
    <Card withBorder radius="md" padding="lg">
      <Title order={4} mb="md">
        {t("lead.person")}
      </Title>
      <Stack gap="xs">
        {items.map(([label, value]) => (
          <Group key={label} gap="xs" wrap="nowrap" align="baseline">
            <Text size="xs" c="dimmed" w={120}>
              {label}
            </Text>
            <Text size="sm" component="div">
              {value || "—"}
            </Text>
          </Group>
        ))}
      </Stack>
    </Card>
  );
}

function History({ leadId }: { leadId: string }) {
  const { t } = useTranslation();
  const formatMoney = useFormatMoney();
  const history = useListLeadStageHistory(leadId, { pageSize: 100 });
  const formatTime = useFormatDateTime();
  const stageName = (stage: { name: string } | undefined) => stage?.name ?? t("lead.deletedStage");

  return (
    <Card withBorder radius="md" padding="lg">
      <Title order={4} mb="md">
        {t("lead.history")}
      </Title>
      {history.isPending ? (
        <Loader size="xs" aria-label={t("common.loading")} />
      ) : history.isError ? (
        <Text size="sm" c="red">
          {t(apiErrorKey(history.error))}
        </Text>
      ) : (
        <Timeline bulletSize={14} lineWidth={2}>
          {history.data.items.map((change) => (
            <Timeline.Item
              key={change.id}
              title={
                <Group gap="xs" align="baseline">
                  <Text size="sm" fw={600}>
                    {change.creation
                      ? t("lead.historyCreated", { stage: stageName(change.toStage) })
                      : t("lead.change", {
                          from: stageName(change.fromStage),
                          to: stageName(change.toStage),
                        })}
                  </Text>
                  {change.correction && <Badge color="orange">{t("lead.correction")}</Badge>}
                </Group>
              }
            >
              <Text size="xs" c="dimmed">
                {[
                  formatTime(change.changedAt),
                  change.changedBy?.name,
                  change.amount === undefined ? undefined : formatMoney(change.amount),
                ]
                  .filter(Boolean)
                  .join(", ")}
              </Text>
              {change.reason && (
                <Text size="sm" style={{ whiteSpace: "pre-wrap" }}>
                  {change.reason}
                </Text>
              )}
            </Timeline.Item>
          ))}
        </Timeline>
      )}
    </Card>
  );
}
