import {
  Alert,
  Avatar,
  Button,
  Card,
  Group,
  Loader,
  Stack,
  Text,
  Title,
  Tooltip,
} from "@mantine/core";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, useNavigate } from "react-router";
import {
  useChangeLeadStage,
  useGetLeadBoard,
  useListLeads,
} from "../api/generated/endpoints/lead-controller/lead-controller";
import type {
  GetLeadBoardParams,
  LeadBoardColumnResponse,
  LeadListItemResponse,
  LeadStageResponse,
} from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDay, useFormatMoney, useToday } from "../shared/format";
import { refreshLeads } from "./leadCache";
import { nextMove } from "./leadStages";

/**
 * The open stages and Won as columns. A card is dragged to the next stage only, the same rule as the
 * button on the lead; dropping on Won opens the win page; Lost and Disqualified are in the table.
 */
export function LeadBoard({ filter }: { filter: GetLeadBoardParams }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const board = useGetLeadBoard(filter);
  const [dragged, setDragged] = useState<LeadListItemResponse>();
  const change = useChangeLeadStage({
    mutation: {
      onSuccess: (lead) => {
        notifications.show({
          color: "green",
          message: t("lead.moved", { stage: lead.stage.name }),
        });
        void refreshLeads(queryClient);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
        void refreshLeads(queryClient);
      },
    },
  });

  if (board.isPending) {
    return <Loader size="sm" aria-label={t("common.loading")} />;
  }
  if (board.isError) {
    return (
      <Alert color="red">
        <Group justify="space-between">
          {t(apiErrorKey(board.error))}
          <Button size="xs" variant="default" onClick={() => void board.refetch()}>
            {t("common.retry")}
          </Button>
        </Group>
      </Alert>
    );
  }
  const stages = board.data.columns.map((column) => column.stage);
  const target = (lead: LeadListItemResponse) => nextMove(stages, lead.stage.id, lead.hasQuote);
  const canDrop = (stage: LeadStageResponse) => {
    if (dragged === undefined || dragged.stage.id === stage.id) {
      return false;
    }
    if (stage.outcome === "WON") {
      return dragged.stage.outcome === undefined;
    }
    const move = target(dragged);
    return move.kind !== "none" && move.stage.id === stage.id;
  };
  const drop = (lead: LeadListItemResponse, stage: LeadStageResponse) => {
    if (stage.outcome === "WON") {
      void navigate(`/leads/${lead.id}/win`);
      return;
    }
    const move = target(lead);
    if (move.kind === "needsQuote") {
      notifications.show({ message: t("lead.needsQuote", { stage: move.stage.name }) });
    } else if (move.kind === "move") {
      change.mutate({ id: lead.id, data: { stageId: move.stage.id, version: lead.version } });
    }
  };

  return (
    <Stack gap="xs">
      <Text size="sm" c="dimmed">
        {t("lead.boardHint")}
      </Text>
      <Group align="flex-start" wrap="nowrap" gap="sm" style={{ overflowX: "auto" }} pb="sm">
        {board.data.columns.map((column) => (
          <Column
            key={column.stage.id}
            column={column}
            filter={filter}
            wonSince={board.data.wonSince}
            pageSize={board.data.cardsPerColumn}
            state={
              dragged === undefined || dragged.stage.id === column.stage.id
                ? "idle"
                : canDrop(column.stage)
                  ? "ok"
                  : "no"
            }
            onDrag={setDragged}
            onDrop={() => {
              if (dragged !== undefined && canDrop(column.stage)) {
                drop(dragged, column.stage);
              }
              setDragged(undefined);
            }}
          />
        ))}
      </Group>
    </Stack>
  );
}

function Column(props: {
  column: LeadBoardColumnResponse;
  filter: GetLeadBoardParams;
  wonSince: string;
  pageSize: number;
  state: "idle" | "ok" | "no";
  onDrag: (lead: LeadListItemResponse | undefined) => void;
  onDrop: () => void;
}) {
  const { t } = useTranslation();
  const formatMoney = useFormatMoney();
  const { column } = props;
  // Page 1 of the list is the board's own cards; "show more" adds the next pages
  const [pages, setPages] = useState(1);
  const shown = Math.min(column.count, pages * props.pageSize);
  const border =
    props.state === "ok" ? "2px dashed var(--mantine-color-blue-5)" : "2px solid transparent";

  return (
    <Card
      component="section"
      aria-label={column.stage.name}
      w={280}
      miw={280}
      padding="sm"
      radius="md"
      bg="gray.0"
      style={{ border, opacity: props.state === "no" ? 0.6 : 1 }}
      onDragOver={(event) => {
        if (props.state === "ok") {
          event.preventDefault();
        }
      }}
      onDrop={(event) => {
        event.preventDefault();
        props.onDrop();
      }}
    >
      <Group justify="space-between" mb="sm" gap={4}>
        <Group gap={6}>
          <Title order={3} fz="sm">
            {column.stage.name}
          </Title>
          <Text size="xs" c="dimmed">
            {column.count}
          </Text>
        </Group>
        {column.totalAmount > 0 && (
          <Text size="sm" fw={600}>
            {formatMoney(column.totalAmount)}
          </Text>
        )}
      </Group>
      <Stack gap="xs">
        {column.count === 0 && (
          <Text size="sm" c="dimmed">
            {t("lead.noLeadsHere")}
          </Text>
        )}
        {column.items.map((lead) => (
          <LeadCard key={lead.id} lead={lead} onDrag={props.onDrag} />
        ))}
        {Array.from({ length: pages - 1 }, (_, index) => (
          <MoreCards
            key={index + 2}
            page={index + 2}
            pageSize={props.pageSize}
            stageId={column.stage.id}
            closedFrom={column.stage.outcome === "WON" ? props.wonSince : undefined}
            filter={props.filter}
            onDrag={props.onDrag}
          />
        ))}
        {shown < column.count && (
          <Button
            variant="subtle"
            size="xs"
            onClick={() => {
              setPages((current) => current + 1);
            }}
          >
            {t("lead.showMore")}
          </Button>
        )}
      </Stack>
    </Card>
  );
}

/** One more page of a column, read from the lead list in the board's order. */
function MoreCards(props: {
  page: number;
  pageSize: number;
  stageId: string;
  closedFrom: string | undefined;
  filter: GetLeadBoardParams;
  onDrag: (lead: LeadListItemResponse | undefined) => void;
}) {
  const { t } = useTranslation();
  const leads = useListLeads({
    ...props.filter,
    stageId: props.stageId,
    ...(props.closedFrom ? { closedFrom: props.closedFrom } : {}),
    sort: "CREATED",
    direction: "DESC",
    page: props.page,
    pageSize: props.pageSize,
  });
  if (leads.isPending) {
    return <Loader size="xs" aria-label={t("common.loading")} />;
  }
  if (leads.isError) {
    return (
      <Text size="sm" c="red">
        {t(apiErrorKey(leads.error))}
      </Text>
    );
  }
  return leads.data.items.map((lead) => (
    <LeadCard key={lead.id} lead={lead} onDrag={props.onDrag} />
  ));
}

function LeadCard(props: {
  lead: LeadListItemResponse;
  onDrag: (lead: LeadListItemResponse | undefined) => void;
}) {
  const { t } = useTranslation();
  const formatMoney = useFormatMoney();
  const formatDay = useFormatDay();
  const today = useToday();
  const { lead } = props;
  const open = lead.stage.outcome === undefined;
  const overdue = open && lead.expectedCloseDate !== undefined && lead.expectedCloseDate < today();
  const navigate = useNavigate();

  return (
    <Card
      withBorder
      padding="sm"
      radius="md"
      draggable={open}
      style={{ cursor: open ? "grab" : "pointer" }}
      onDragStart={(event) => {
        event.dataTransfer.setData("text/plain", lead.id);
        event.dataTransfer.effectAllowed = "move";
        props.onDrag(lead);
      }}
      onDragEnd={() => {
        props.onDrag(undefined);
      }}
      // The whole card opens the lead (a drag is no click); the name stays a link for the keyboard and a new tab
      onClick={(event) => {
        if ((event.target as HTMLElement).closest("a, button") !== null) return;
        void navigate(`/leads/${lead.id}`);
      }}
    >
      <Stack gap={2}>
        <Text component={Link} to={`/leads/${lead.id}`} draggable={false} fw={600} size="sm">
          {lead.name}
        </Text>
        <Text size="xs" c="dimmed">
          {[lead.personName, lead.companyName].filter(Boolean).join(", ")}
        </Text>
      </Stack>
      <Group justify="space-between" align="flex-end" mt="xs" wrap="nowrap">
        <div>
          {lead.amount !== undefined && (
            <Text size="sm" fw={600}>
              {formatMoney(lead.amount)}
            </Text>
          )}
          {open && lead.expectedCloseDate && (
            <Text size="xs" c={overdue ? "red.8" : "dimmed"}>
              {t("lead.closeDate")} {formatDay(lead.expectedCloseDate)}
            </Text>
          )}
        </div>
        {lead.owner && (
          <Tooltip label={lead.owner.name}>
            <Avatar name={lead.owner.name} color="initials" size={26} />
          </Tooltip>
        )}
      </Group>
    </Card>
  );
}
