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
  useChangeProjectStage,
  useGetProjectBoard,
  useListProjects,
} from "../api/generated/endpoints/project-controller/project-controller";
import type {
  GetProjectBoardParams,
  ProjectBoardColumnResponse,
  ProjectListItemResponse,
} from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDay, useFormatMoney, useToday } from "../shared/format";
import { refreshProjects } from "./projectCache";

/** The statuses as columns. A card can be dragged to any other status. */
export function ProjectBoard({ filter }: { filter: GetProjectBoardParams }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const board = useGetProjectBoard(filter);
  const [dragged, setDragged] = useState<ProjectListItemResponse>();
  const change = useChangeProjectStage({
    mutation: {
      onSuccess: (project) => {
        notifications.show({
          color: "green",
          message: t("project.moved", { stage: project.stage.name }),
        });
        void refreshProjects(queryClient);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
        void refreshProjects(queryClient);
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

  return (
    <Stack gap="xs">
      <Text size="sm" c="dimmed">
        {t("project.boardHint")}
      </Text>
      <Group align="flex-start" wrap="nowrap" gap="sm" style={{ overflowX: "auto" }} pb="sm">
        {board.data.columns.map((column) => (
          <Column
            key={column.stage.id}
            column={column}
            filter={filter}
            completedSince={board.data.completedSince}
            pageSize={board.data.cardsPerColumn}
            state={dragged === undefined || dragged.stage.id === column.stage.id ? "idle" : "ok"}
            onDrag={setDragged}
            onDrop={() => {
              if (dragged !== undefined && dragged.stage.id !== column.stage.id) {
                change.mutate({
                  id: dragged.id,
                  data: { stageId: column.stage.id, version: dragged.version },
                });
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
  column: ProjectBoardColumnResponse;
  filter: GetProjectBoardParams;
  completedSince: string;
  pageSize: number;
  state: "idle" | "ok";
  onDrag: (project: ProjectListItemResponse | undefined) => void;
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
      style={{ border }}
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
            {t("project.noneHere")}
          </Text>
        )}
        {column.items.map((project) => (
          <ProjectCard key={project.id} project={project} onDrag={props.onDrag} />
        ))}
        {Array.from({ length: pages - 1 }, (_, index) => (
          <MoreCards
            key={index + 2}
            page={index + 2}
            pageSize={props.pageSize}
            stageId={column.stage.id}
            completedFrom={column.stage.completed ? props.completedSince : undefined}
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
            {t("project.showMore")}
          </Button>
        )}
      </Stack>
    </Card>
  );
}

/** One more page of a column, read from the project list in the board's order. */
function MoreCards(props: {
  page: number;
  pageSize: number;
  stageId: string;
  completedFrom: string | undefined;
  filter: GetProjectBoardParams;
  onDrag: (project: ProjectListItemResponse | undefined) => void;
}) {
  const { t } = useTranslation();
  const projects = useListProjects({
    ...props.filter,
    stageId: props.stageId,
    ...(props.completedFrom ? { completedFrom: props.completedFrom } : {}),
    sort: "CREATED",
    direction: "DESC",
    page: props.page,
    pageSize: props.pageSize,
  });
  if (projects.isPending) {
    return <Loader size="xs" aria-label={t("common.loading")} />;
  }
  if (projects.isError) {
    return (
      <Text size="sm" c="red">
        {t(apiErrorKey(projects.error))}
      </Text>
    );
  }
  return projects.data.items.map((project) => (
    <ProjectCard key={project.id} project={project} onDrag={props.onDrag} />
  ));
}

function ProjectCard(props: {
  project: ProjectListItemResponse;
  onDrag: (project: ProjectListItemResponse | undefined) => void;
}) {
  const { t } = useTranslation();
  const formatMoney = useFormatMoney();
  const formatDay = useFormatDay();
  const today = useToday();
  const { project } = props;
  const overdue =
    !project.stage.completed && project.dueDate !== undefined && project.dueDate < today();
  const navigate = useNavigate();

  return (
    <Card
      withBorder
      padding="sm"
      radius="md"
      draggable
      style={{ cursor: "grab" }}
      onDragStart={(event) => {
        event.dataTransfer.setData("text/plain", project.id);
        event.dataTransfer.effectAllowed = "move";
        props.onDrag(project);
      }}
      onDragEnd={() => {
        props.onDrag(undefined);
      }}
      // The whole card opens the project (a drag is no click); the name stays a link for the keyboard and a new tab
      onClick={(event) => {
        if ((event.target as HTMLElement).closest("a, button") !== null) return;
        void navigate(`/projects/${project.id}`);
      }}
    >
      <Stack gap={2}>
        <Text component={Link} to={`/projects/${project.id}`} draggable={false} fw={600} size="sm">
          {project.name}
        </Text>
        {project.customer && (
          <Text size="xs" c="dimmed">
            {project.customer.name}
          </Text>
        )}
      </Stack>
      <Group justify="space-between" align="flex-end" mt="xs" wrap="nowrap">
        <div>
          {project.amount !== undefined && (
            <Text size="sm" fw={600}>
              {formatMoney(project.amount)}
            </Text>
          )}
          {project.dueDate && (
            <Text size="xs" c={overdue ? "red.8" : "dimmed"}>
              {t("project.dueDate")} {formatDay(project.dueDate)}
            </Text>
          )}
        </div>
        {project.owner && (
          <Tooltip label={project.owner.name}>
            <Avatar name={project.owner.name} color="initials" size={26} />
          </Tooltip>
        )}
      </Group>
    </Card>
  );
}
