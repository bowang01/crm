import {
  ActionIcon,
  Badge,
  Button,
  Checkbox,
  ColorSwatch,
  Group,
  Select,
  Switch,
  Text,
  TextInput,
  Title,
} from "@mantine/core";
import { ArrowDown, ArrowUp, Plus, Trash2 } from "lucide-react";
import { type ReactNode, useState } from "react";
import { useTranslation } from "react-i18next";
import { isClosedStage, type LifecycleStage, PROJECT_DONE, STATUS_COLORS } from "../model";
import { useStore } from "../store";
import { toast } from "../toast";
import { ComebackTag, Muted, Panel, STAGE_COLORS } from "../ui";

// The admin decides which steps accounts, leads and projects go through.
// Nothing changes until it is saved.

interface EditorProps {
  stages: LifecycleStage[];
  onChange: (stages: LifecycleStage[]) => void;
  countOf: (id: string) => ReactNode;
  isUsed: (id: string) => boolean;
  /** Outcomes that the system depends on: always last, only the colour can change. */
  isFixed?: (id: string) => boolean;
  withQuote?: boolean;
}

function StageEditor({ stages, onChange, countOf, isUsed, isFixed, withQuote }: EditorProps) {
  const { t } = useTranslation();
  const fixed = stages.filter((s) => isFixed?.(s.id));
  const free = stages.filter((s) => !isFixed?.(s.id));

  const change = (id: string, values: Partial<LifecycleStage>) =>
    onChange(stages.map((s) => (s.id === id ? { ...s, ...values } : s)));
  const move = (index: number, by: 1 | -1) => {
    const next = [...free];
    const [stage] = next.splice(index, 1);
    if (stage) next.splice(index + by, 0, stage);
    onChange([...next, ...fixed]);
  };
  const color = (stage: LifecycleStage) => (
    <Select
      value={stage.color}
      aria-label={t("lifecycle.color")}
      allowDeselect={false}
      onChange={(value) => value && change(stage.id, { color: value })}
      leftSection={
        <ColorSwatch size={14} color={`var(--mantine-color-${STAGE_COLORS[stage.color]}-6)`} />
      }
      data={STATUS_COLORS.map((value) => ({ value, label: t(`lifecycle.colors.${value}`) }))}
      renderOption={({ option }) => (
        <Badge color={STAGE_COLORS[option.value as LifecycleStage["color"]]}>{option.label}</Badge>
      )}
    />
  );

  return (
    <>
      <ul className="rows lifecycle">
        {free.map((stage, i) => (
          <li key={stage.id}>
            <TextInput
              value={stage.name}
              maxLength={30}
              aria-label={t("lifecycle.name")}
              error={!isNameOk(stage, stages)}
              onChange={(e) => change(stage.id, { name: e.currentTarget.value })}
            />
            {color(stage)}
            <span className="row-sub">
              <Muted>{countOf(stage.id)}</Muted>
              {withQuote && (
                <Checkbox
                  size="xs"
                  label={t("lifecycle.needsQuote")}
                  checked={stage.needsQuote ?? false}
                  onChange={(e) => change(stage.id, { needsQuote: e.currentTarget.checked })}
                />
              )}
            </span>
            <Group gap={4} wrap="nowrap">
              <ActionIcon
                variant="default"
                size="lg"
                aria-label={t("lifecycle.up")}
                disabled={i === 0}
                onClick={() => move(i, -1)}
              >
                <ArrowUp size={16} />
              </ActionIcon>
              <ActionIcon
                variant="default"
                size="lg"
                aria-label={t("lifecycle.down")}
                disabled={i === free.length - 1}
                onClick={() => move(i, 1)}
              >
                <ArrowDown size={16} />
              </ActionIcon>
              <ActionIcon
                variant="default"
                size="lg"
                aria-label={t("common.delete")}
                disabled={free.length === 1 || isUsed(stage.id)}
                onClick={() => onChange(stages.filter((s) => s.id !== stage.id))}
              >
                <Trash2 size={16} />
              </ActionIcon>
            </Group>
          </li>
        ))}
        {fixed.map((stage) => (
          <li key={stage.id}>
            <strong>{stage.name}</strong>
            {color(stage)}
            <Muted>{countOf(stage.id)}</Muted>
            <Muted>{t("lifecycle.fixed")}</Muted>
          </li>
        ))}
      </ul>
      <Text size="sm" c="dimmed" my="md">
        {t("lifecycle.deleteHint")}
      </Text>
      <Button
        variant="light"
        size="xs"
        style={{ alignSelf: "flex-start" }}
        leftSection={<Plus size={14} />}
        onClick={() =>
          onChange([...free, { id: `s${Date.now()}`, name: "", color: "default" }, ...fixed])
        }
      >
        {t("lifecycle.add")}
      </Button>
    </>
  );
}

const nameOf = (s: LifecycleStage) => s.name.trim().toLowerCase();
const isNameOk = (stage: LifecycleStage, all: LifecycleStage[]) =>
  nameOf(stage) !== "" && all.every((s) => s === stage || nameOf(s) !== nameOf(stage));

function SaveButton({ stages, onSave }: { stages: LifecycleStage[]; onSave: () => void }) {
  const { t } = useTranslation();
  const isValid = stages.every((s) => isNameOk(s, stages));
  return (
    <Group mt="lg">
      <Button
        disabled={!isValid}
        onClick={() => {
          onSave();
          toast.success(t("lifecycle.saved"));
        }}
      >
        {t("common.save")}
      </Button>
      {!isValid && <Muted>{t("lifecycle.invalid")}</Muted>}
    </Group>
  );
}

export function AccountLifecycle() {
  const { t } = useTranslation();
  const { lifecycle, accounts, segments, saveLifecycle } = useStore();
  const [draft, setDraft] = useState(lifecycle);
  const set = (values: Partial<typeof draft>) => setDraft({ ...draft, ...values });

  const countOf = (id: string) => accounts.filter((a) => a.status === id).length;
  const options = draft.stages.map((s) => ({ value: s.id, label: s.name }));

  return (
    <Panel title={t("lifecycle.account")}>
      <p className="hint">{t("lifecycle.accountHint")}</p>
      <StageEditor
        stages={draft.stages}
        onChange={(stages) => set({ stages })}
        countOf={(id) => t("lifecycle.accounts", { count: countOf(id) })}
        isUsed={(id) =>
          countOf(id) > 0 ||
          id === draft.newId ||
          id === draft.wonId ||
          segments.some((s) => s.rule.accountStatus === id)
        }
      />

      <Title order={3} fz="sm" mt="xl" mb="sm">
        {t("lifecycle.automatic")}
      </Title>
      <div className="setting-row">
        <span>{t("lifecycle.newAccount")}</span>
        <Select
          aria-label={t("lifecycle.newAccount")}
          allowDeselect={false}
          value={draft.newId}
          onChange={(newId) => newId && set({ newId })}
          data={options}
        />
      </div>
      <div className="setting-row">
        <span>{t("lifecycle.wonLead")}</span>
        <Select
          aria-label={t("lifecycle.wonLead")}
          allowDeselect={false}
          value={draft.wonId}
          onChange={(wonId) => wonId && set({ wonId })}
          data={options}
        />
      </div>

      <Title order={3} fz="sm" mt="xl" mb="sm">
        {t("lifecycle.labels")}
      </Title>
      <p className="hint">{t("lifecycle.labelsHint")}</p>
      {(["RETURNED", "RESURRECTED"] as const).map((key) => (
        <label key={key} className="setting-row">
          <span>
            <ComebackTag value={key} /> {t(`comeback.${key}_why`)}
          </span>
          <Switch
            checked={draft.labels[key]}
            onChange={(e) => set({ labels: { ...draft.labels, [key]: e.currentTarget.checked } })}
          />
        </label>
      ))}
      <SaveButton stages={draft.stages} onSave={() => saveLifecycle({ account: draft })} />
    </Panel>
  );
}

export function LeadLifecycle() {
  const { t } = useTranslation();
  const { leadStages, leads, saveLifecycle } = useStore();
  const [stages, setStages] = useState(leadStages);
  const countOf = (id: string) => leads.filter((l) => l.stage === id).length;
  return (
    <Panel title={t("lifecycle.lead")}>
      <p className="hint">{t("lifecycle.leadHint")}</p>
      <StageEditor
        stages={stages}
        onChange={setStages}
        countOf={(id) => t("home.leads", { count: countOf(id) })}
        isUsed={(id) => countOf(id) > 0}
        isFixed={isClosedStage}
        withQuote
      />
      <SaveButton stages={stages} onSave={() => saveLifecycle({ lead: stages })} />
    </Panel>
  );
}

export function ProjectLifecycle() {
  const { t } = useTranslation();
  const { projectStages, projects, saveLifecycle } = useStore();
  const [stages, setStages] = useState(projectStages);
  const countOf = (id: string) => projects.filter((x) => x.status === id).length;
  return (
    <Panel title={t("lifecycle.project")}>
      <p className="hint">{t("lifecycle.projectHint")}</p>
      <StageEditor
        stages={stages}
        onChange={setStages}
        countOf={(id) => t("lifecycle.projects", { count: countOf(id) })}
        isUsed={(id) => countOf(id) > 0}
        isFixed={(id) => id === PROJECT_DONE}
      />
      <SaveButton stages={stages} onSave={() => saveLifecycle({ project: stages })} />
    </Panel>
  );
}
