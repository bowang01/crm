import { Anchor, Card } from "@mantine/core";
import { SquareCheckBig } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { TASK_GROUPS, TaskItem, useMyTasks } from "../history";
import { Notice, PageBody, PageHeader, Panel } from "../ui";

export function MyTasks() {
  const { t } = useTranslation();
  const { groups, done } = useMyTasks();
  const [showDone, setShowDone] = useState(false);
  const filled = TASK_GROUPS.filter((group) => groups[group].length > 0);

  return (
    <>
      <PageHeader title={t("nav.tasks")} />
      <PageBody>
        <div className="stack">
          {filled.length === 0 && (
            <Card>
              <Notice icon={<SquareCheckBig size={24} />} title={t("task.empty")} />
            </Card>
          )}
          {filled.map((group) => (
            <Panel
              key={group}
              title={t(`task.groups.${group}`)}
              count={groups[group].length}
              danger={group === "overdue"}
            >
              <ul className="task-list">
                {groups[group].map((k) => (
                  <TaskItem key={k.id} task={k} detailed />
                ))}
              </ul>
            </Panel>
          ))}
          {done.length > 0 && (
            <div>
              <Anchor
                component="button"
                type="button"
                size="sm"
                onClick={() => setShowDone(!showDone)}
              >
                {showDone ? t("task.hideDone") : t("task.showDone", { n: done.length })}
              </Anchor>
            </div>
          )}
          {showDone && done.length > 0 && (
            <Panel title={t("task.groups.done")} count={done.length}>
              <ul className="task-list">
                {done.map((k) => (
                  <TaskItem key={k.id} task={k} detailed />
                ))}
              </ul>
            </Panel>
          )}
        </div>
      </PageBody>
    </>
  );
}
