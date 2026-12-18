import { Card, Group, Stack, Text, Title } from "@mantine/core";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, useNavigate } from "react-router";
import { formatDay, formatMoney, formatWholeMoney, useTime } from "../format";
import { isClosedStage, type Lead, type Stage } from "../model";
import { userName, useStore } from "../store";
import { toast } from "../toast";
import { ComebackTag, Count, Muted, NameAvatar } from "../ui";
import { QuoteModal } from "./LeadDetail";

/** The open stages and Won as columns. Dragging follows the same rules as the buttons on the lead. */
export function LeadBoard({ rows }: { rows: Lead[] }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const { openStages, leadStages, nextStage, moveStage, stageName } = useStore();
  const [dragged, setDragged] = useState<Lead>();
  const [quoting, setQuoting] = useState<{ lead: Lead; to: Stage }>();

  const columns = [...openStages, ...leadStages.filter((s) => s.id === "WON")];
  const canDrop = (to: Stage) =>
    dragged !== undefined && (to === "WON" || to === nextStage(dragged.stage));
  const drop = (lead: Lead, to: Stage) => {
    const needsQuote = leadStages.some((s) => s.id === to && s.needsQuote);
    if (to === "WON") navigate(`/leads/${lead.id}/win`);
    else if (needsQuote && lead.amount === undefined) setQuoting({ lead, to });
    else {
      moveStage(lead.id, to);
      toast.success(t("lead.moved", { stage: stageName(to) }));
    }
  };

  return (
    <>
      <p className="hint">{t("lead.boardHint")}</p>
      <div className="board">
        {columns.map((column) => {
          const cards = rows.filter((l) => l.stage === column.id);
          const total = cards.reduce((sum, l) => sum + (l.amount ?? 0), 0);
          const state =
            !dragged || dragged.stage === column.id ? "" : canDrop(column.id) ? "ok" : "no";
          return (
            <section
              key={column.id}
              className={`board-column ${state}`}
              aria-label={column.name}
              onDragOver={(e) => canDrop(column.id) && e.preventDefault()}
              onDrop={(e) => {
                e.preventDefault();
                if (dragged && canDrop(column.id)) drop(dragged, column.id);
                setDragged(undefined);
              }}
            >
              <Group justify="space-between" mb="sm" mih={24} gap={4}>
                <Group gap={6}>
                  <Title order={2} fz="sm">
                    {column.name}
                  </Title>
                  <Count value={cards.length} />
                </Group>
                {total > 0 && (
                  <Text size="sm" className="number">
                    {formatWholeMoney(total)}
                  </Text>
                )}
              </Group>
              <Stack gap="xs">
                {cards.length === 0 && (
                  <Text size="sm" c="dimmed">
                    {t("lead.noLeadsHere")}
                  </Text>
                )}
                {cards.map((l) => (
                  <LeadCard
                    key={l.id}
                    lead={l}
                    onDrag={(isDragging) => setDragged(isDragging ? l : undefined)}
                  />
                ))}
              </Stack>
            </section>
          );
        })}
      </div>
      {quoting && (
        <QuoteModal lead={quoting.lead} to={quoting.to} onClose={() => setQuoting(undefined)} />
      )}
    </>
  );
}

function LeadCard({ lead: l, onDrag }: { lead: Lead; onDrag: (isDragging: boolean) => void }) {
  const { t } = useTranslation();
  const time = useTime();
  const { companyOf, leadComeback } = useStore();
  const closed = isClosedStage(l.stage);
  const company = companyOf(l);
  const overdue =
    !closed && l.expectedCloseDate !== undefined && l.expectedCloseDate < time.today();
  return (
    <Card
      padding="sm"
      radius="md"
      className="lead-card"
      draggable={!closed}
      onDragStart={(e) => {
        e.dataTransfer.setData("text/plain", l.id);
        e.dataTransfer.effectAllowed = "move";
        onDrag(true);
      }}
      onDragEnd={() => onDrag(false)}
    >
      <Stack gap={4} align="flex-start" fz="sm">
        <Text
          component={Link}
          to={`/leads/${l.id}`}
          draggable={false}
          inherit
          fw={600}
          c="var(--mantine-color-anchor)"
        >
          {l.projectName}
        </Text>
        <Muted>{[l.name, company].filter(Boolean).join(", ")}</Muted>
        <ComebackTag value={leadComeback(l)} />
      </Stack>
      <Group justify="space-between" align="flex-end" mt="xs" wrap="nowrap">
        <div>
          {l.amount !== undefined && (
            <Text size="sm" fw={600} className="number">
              {formatMoney(l.amount)}
            </Text>
          )}
          {l.expectedCloseDate && !closed && (
            <Text size="xs" c={overdue ? "red.8" : "dimmed"}>
              {t("lead.closeDate")} {formatDay(l.expectedCloseDate)}
            </Text>
          )}
        </div>
        <span title={userName(l.ownerId)}>
          <NameAvatar name={userName(l.ownerId)} size={26} />
        </span>
      </Group>
    </Card>
  );
}
