/**
 * The stage rules of docs/domain-model.md ("Stages") as the buttons and the board offer them. The server
 * checks them again; these only decide what is shown.
 */
export interface StageLike {
  id: string;
  name: string;
  outcome?: string;
  needsQuote: boolean;
}

export type NextMove =
  { kind: "move"; stage: StageLike } | { kind: "needsQuote"; stage: StageLike } | { kind: "none" };

/** The open stage after the current one, in the order the stages come in (by position). */
export function nextMove(stages: StageLike[], currentId: string, hasQuote: boolean): NextMove {
  const open = stages.filter((stage) => stage.outcome === undefined);
  const index = open.findIndex((stage) => stage.id === currentId);
  const next = index < 0 ? undefined : open[index + 1];
  if (next === undefined) {
    return { kind: "none" };
  }
  return next.needsQuote && !hasQuote
    ? { kind: "needsQuote", stage: next }
    : { kind: "move", stage: next };
}

/** A lead with a quote is lost; one without is disqualified. */
export function closingOutcome(hasQuote: boolean): "LOST" | "DISQUALIFIED" {
  return hasQuote ? "LOST" : "DISQUALIFIED";
}

/** Any other stage except Won; stages that need a quote, and Lost, only with a quote. */
export function correctionTargets(
  stages: StageLike[],
  currentId: string,
  hasQuote: boolean,
): StageLike[] {
  const current = stages.find((stage) => stage.id === currentId);
  if (current?.outcome === "WON") {
    return [];
  }
  return stages.filter(
    (stage) =>
      stage.id !== currentId &&
      stage.outcome !== "WON" &&
      (hasQuote || (!stage.needsQuote && stage.outcome !== "LOST")),
  );
}

export function isClosed(stage: { outcome?: string }): boolean {
  return stage.outcome !== undefined;
}
