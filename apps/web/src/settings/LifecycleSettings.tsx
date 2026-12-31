import {
  ActionIcon,
  Alert,
  Badge,
  Button,
  Checkbox,
  ColorSwatch,
  Group,
  Loader,
  Select,
  Stack,
  Switch,
  Table,
  Text,
  TextInput,
  Title,
} from "@mantine/core";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { ArrowDown, ArrowUp, Plus, Trash2 } from "lucide-react";
import { type ReactNode, useState } from "react";
import { useTranslation } from "react-i18next";
import {
  getListStagesQueryKey,
  useListStages,
  useSaveStages,
} from "../api/generated/endpoints/lifecycle-stage-controller/lifecycle-stage-controller";
import {
  useGetCustomerLifecycle,
  useSaveCustomerLifecycle,
} from "../api/generated/endpoints/tenant-settings-controller/tenant-settings-controller";
import type {
  CustomerLifecycleSettingsResponse,
  LifecycleStageResponse,
  ListStagesKind,
} from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { invalidateTenantSettings } from "./tenantSettingsCache";

// The admin decides which steps leads and projects go through and which statuses customers have.
// Nothing changes until Save is pressed; the whole list is saved at once.

const STAGE_COLORS = ["gray", "cyan", "blue", "green", "yellow", "orange", "red", "grape"] as const;
type StageColor = (typeof STAGE_COLORS)[number];

const isStageColor = (value: string): value is StageColor =>
  (STAGE_COLORS as readonly string[]).includes(value);

/** A row of the editor: a saved stage, or a new one without id. */
interface DraftStage {
  key: string;
  id?: string;
  name: string;
  color: StageColor;
  needsQuote: boolean;
  version: number;
  fixed: boolean;
  inUse: boolean;
  recordCount: number;
}

const toDraft = (stage: LifecycleStageResponse): DraftStage => ({
  key: stage.id,
  id: stage.id,
  name: stage.name,
  color: isStageColor(stage.color) ? stage.color : "gray",
  needsQuote: stage.needsQuote,
  version: stage.version,
  fixed: stage.outcome !== undefined,
  // Settings managers always get it; unknown counts as in use
  inUse: stage.inUse ?? true,
  recordCount: stage.recordCount ?? 0,
});

const nameOf = (stage: DraftStage) => stage.name.trim().toLowerCase();
const isNameOk = (stage: DraftStage, all: DraftStage[]) =>
  nameOf(stage) !== "" && all.every((other) => other === stage || nameOf(other) !== nameOf(stage));

function StageEditor(props: {
  stages: DraftStage[];
  onChange: (stages: DraftStage[]) => void;
  countOf: (count: number) => string;
  withQuote?: boolean;
}) {
  const { t } = useTranslation();
  const { stages, onChange } = props;
  const fixed = stages.filter((stage) => stage.fixed);
  const open = stages.filter((stage) => !stage.fixed);

  const change = (key: string, values: Partial<DraftStage>) => {
    onChange(stages.map((stage) => (stage.key === key ? { ...stage, ...values } : stage)));
  };
  const move = (index: number, by: 1 | -1) => {
    const next = [...open];
    const [stage] = next.splice(index, 1);
    if (stage) next.splice(index + by, 0, stage);
    onChange([...next, ...fixed]);
  };
  const colorSelect = (stage: DraftStage) => (
    <Select
      w={150}
      value={stage.color}
      aria-label={t("lifecycle.color")}
      allowDeselect={false}
      onChange={(value) => {
        if (value !== null && isStageColor(value)) change(stage.key, { color: value });
      }}
      leftSection={<ColorSwatch size={14} color={`var(--mantine-color-${stage.color}-6)`} />}
      data={STAGE_COLORS.map((value) => ({ value, label: t(`lifecycle.colors.${value}`) }))}
      renderOption={({ option }) => <Badge color={option.value}>{option.label}</Badge>}
    />
  );

  return (
    <Stack gap="sm">
      <Table.ScrollContainer minWidth={400} type="native">
        <Table verticalSpacing="xs">
          <Table.Tbody>
            {open.map((stage, index) => (
              <Table.Tr key={stage.key}>
                <Table.Td>
                  <TextInput
                    value={stage.name}
                    maxLength={30}
                    aria-label={t("lifecycle.name")}
                    error={!isNameOk(stage, stages)}
                    onChange={(event) => {
                      change(stage.key, { name: event.currentTarget.value });
                    }}
                  />
                </Table.Td>
                <Table.Td>{colorSelect(stage)}</Table.Td>
                <Table.Td>
                  <Text size="sm" c="dimmed">
                    {props.countOf(stage.recordCount)}
                  </Text>
                </Table.Td>
                {props.withQuote && (
                  <Table.Td>
                    <Checkbox
                      size="xs"
                      label={t("lifecycle.needsQuote")}
                      checked={stage.needsQuote}
                      onChange={(event) => {
                        change(stage.key, { needsQuote: event.currentTarget.checked });
                      }}
                    />
                  </Table.Td>
                )}
                <Table.Td>
                  <Group gap={4} wrap="nowrap" justify="flex-end">
                    <ActionIcon
                      variant="default"
                      size="lg"
                      aria-label={t("lifecycle.up")}
                      disabled={index === 0}
                      onClick={() => {
                        move(index, -1);
                      }}
                    >
                      <ArrowUp size={16} />
                    </ActionIcon>
                    <ActionIcon
                      variant="default"
                      size="lg"
                      aria-label={t("lifecycle.down")}
                      disabled={index === open.length - 1}
                      onClick={() => {
                        move(index, 1);
                      }}
                    >
                      <ArrowDown size={16} />
                    </ActionIcon>
                    <ActionIcon
                      variant="default"
                      size="lg"
                      aria-label={t("common.delete")}
                      disabled={open.length === 1 || stage.inUse}
                      onClick={() => {
                        onChange(stages.filter((other) => other.key !== stage.key));
                      }}
                    >
                      <Trash2 size={16} />
                    </ActionIcon>
                  </Group>
                </Table.Td>
              </Table.Tr>
            ))}
            {fixed.map((stage) => (
              <Table.Tr key={stage.key}>
                <Table.Td>
                  <Text fw={600} px="sm">
                    {stage.name}
                  </Text>
                </Table.Td>
                <Table.Td>{colorSelect(stage)}</Table.Td>
                <Table.Td>
                  <Text size="sm" c="dimmed">
                    {props.countOf(stage.recordCount)}
                  </Text>
                </Table.Td>
                {props.withQuote && <Table.Td />}
                <Table.Td>
                  <Text size="sm" c="dimmed" ta="right">
                    {t("lifecycle.fixed")}
                  </Text>
                </Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      </Table.ScrollContainer>
      <Text size="sm" c="dimmed">
        {t("lifecycle.deleteHint")}
      </Text>
      <Button
        variant="light"
        size="xs"
        style={{ alignSelf: "flex-start" }}
        leftSection={<Plus size={14} />}
        onClick={() => {
          onChange([
            ...open,
            {
              key: crypto.randomUUID(),
              name: "",
              color: "gray",
              needsQuote: false,
              version: 0,
              fixed: false,
              inUse: false,
              recordCount: 0,
            },
            ...fixed,
          ]);
        }}
      >
        {t("lifecycle.add")}
      </Button>
    </Stack>
  );
}

/** Loads the stages of a kind; the editor below starts again from the saved list after each save. */
function StagesPanel(props: {
  kind: ListStagesKind;
  title: string;
  hint: string;
  children: (stages: LifecycleStageResponse[]) => ReactNode;
}) {
  const { t } = useTranslation();
  const stages = useListStages({ kind: props.kind });
  return (
    <Stack gap="md">
      <Title order={3}>{props.title}</Title>
      <Text size="sm" c="dimmed">
        {props.hint}
      </Text>
      {stages.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : stages.isError ? (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(stages.error))}
            <Button size="xs" variant="default" onClick={() => void stages.refetch()}>
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      ) : (
        props.children(stages.data)
      )}
    </Stack>
  );
}

/** A new key whenever the saved stages change, so the draft starts from them again. */
const versionKey = (stages: LifecycleStageResponse[]) =>
  stages.map((stage) => `${stage.id}:${String(stage.version)}`).join(",");

/**
 * Saves the draft list. Saved open stages missing from the draft are sent as deleted, with the version
 * they were read with; the server refuses the save when somebody added a stage meanwhile.
 */
function useSaveStageList(kind: ListStagesKind) {
  const queryClient = useQueryClient();
  const saveStages = useSaveStages();
  return {
    isPending: saveStages.isPending,
    save: async (stages: DraftStage[], saved: LifecycleStageResponse[]) => {
      const kept = new Set(stages.map((stage) => stage.id));
      await saveStages.mutateAsync({
        params: { kind },
        data: {
          stages: stages.map((stage) => ({
            id: stage.id,
            name: stage.name.trim(),
            color: stage.color,
            needsQuote: stage.needsQuote,
            version: stage.version,
          })),
          deleted: saved
            .filter((stage) => stage.outcome === undefined && !kept.has(stage.id))
            .map((stage) => ({ id: stage.id, version: stage.version })),
        },
      });
    },
    refresh: () => queryClient.invalidateQueries({ queryKey: getListStagesQueryKey({ kind }) }),
  };
}

function SaveButton(props: { stages: DraftStage[]; loading: boolean; onSave: () => void }) {
  const { t } = useTranslation();
  const isValid = props.stages.every((stage) => isNameOk(stage, props.stages));
  return (
    <Group mt="md">
      <Button disabled={!isValid} loading={props.loading} onClick={props.onSave}>
        {t("common.save")}
      </Button>
      {!isValid && (
        <Text size="sm" c="dimmed">
          {t("lifecycle.invalid")}
        </Text>
      )}
    </Group>
  );
}

function useSaveFeedback() {
  const { t } = useTranslation();
  return {
    saved: () => notifications.show({ color: "green", message: t("lifecycle.saved") }),
    failed: (error: unknown) =>
      notifications.show({ color: "red", message: t(apiErrorKey(error)) }),
  };
}

function SimpleLifecycle(props: { kind: "LEAD" | "PROJECT"; saved: LifecycleStageResponse[] }) {
  const { t } = useTranslation();
  const [stages, setStages] = useState(() => props.saved.map(toDraft));
  const saveList = useSaveStageList(props.kind);
  const feedback = useSaveFeedback();
  return (
    <>
      <StageEditor
        stages={stages}
        onChange={setStages}
        withQuote={props.kind === "LEAD"}
        countOf={(count) =>
          props.kind === "LEAD"
            ? t("lifecycle.leads", { count })
            : t("lifecycle.projects", { count })
        }
      />
      <SaveButton
        stages={stages}
        loading={saveList.isPending}
        onSave={() => {
          void saveList
            .save(stages, props.saved)
            .then(saveList.refresh)
            .then(feedback.saved, feedback.failed);
        }}
      />
    </>
  );
}

export function LeadLifecycle() {
  const { t } = useTranslation();
  return (
    <StagesPanel kind="LEAD" title={t("lifecycle.lead")} hint={t("lifecycle.leadHint")}>
      {(stages) => <SimpleLifecycle key={versionKey(stages)} kind="LEAD" saved={stages} />}
    </StagesPanel>
  );
}

export function ProjectLifecycle() {
  const { t } = useTranslation();
  return (
    <StagesPanel kind="PROJECT" title={t("lifecycle.project")} hint={t("lifecycle.projectHint")}>
      {(stages) => <SimpleLifecycle key={versionKey(stages)} kind="PROJECT" saved={stages} />}
    </StagesPanel>
  );
}

export function CustomerLifecycle() {
  const { t } = useTranslation();
  const settings = useGetCustomerLifecycle();
  return (
    <StagesPanel kind="CUSTOMER" title={t("lifecycle.customer")} hint={t("lifecycle.customerHint")}>
      {(stages) =>
        settings.data === undefined ? (
          settings.isError ? (
            <Alert color="red">{t(apiErrorKey(settings.error))}</Alert>
          ) : (
            <Loader size="sm" aria-label={t("common.loading")} />
          )
        ) : (
          <CustomerEditor
            key={`${versionKey(stages)}|${String(settings.data.version)}`}
            saved={stages}
            settings={settings.data}
          />
        )
      }
    </StagesPanel>
  );
}

function CustomerEditor(props: {
  saved: LifecycleStageResponse[];
  settings: CustomerLifecycleSettingsResponse;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [stages, setStages] = useState(() => props.saved.map(toDraft));
  const [choices, setChoices] = useState(props.settings);
  // The settings as last saved; after a save its version is the new one, so a retry is not refused
  const [baseline, setBaseline] = useState(props.settings);
  const saveList = useSaveStageList("CUSTOMER");
  const saveSettings = useSaveCustomerLifecycle();
  const feedback = useSaveFeedback();
  // Only saved statuses can be chosen; a new one can be chosen after saving it
  const options = stages
    .filter((stage) => stage.id !== undefined)
    .map((stage) => ({ value: stage.id ?? "", label: stage.name }));
  // A status chosen below counts as in use, so it cannot be deleted
  const chosen = new Set([choices.newCustomerStageId, choices.wonCustomerStageId]);
  const shown = stages.map((stage) =>
    stage.id !== undefined && chosen.has(stage.id) ? { ...stage, inUse: true } : stage,
  );

  const save = async () => {
    const changed =
      choices.newCustomerStageId !== baseline.newCustomerStageId ||
      choices.wonCustomerStageId !== baseline.wonCustomerStageId ||
      choices.showReturnedLabel !== baseline.showReturnedLabel ||
      choices.showResurrectedLabel !== baseline.showResurrectedLabel;
    // The choices first, so a status that is no longer chosen can be deleted with the list.
    // Nothing is reloaded until both are saved, so a failed list keeps the draft on screen.
    if (changed) {
      setBaseline(
        await saveSettings.mutateAsync({ data: { ...choices, version: baseline.version } }),
      );
    }
    await saveList.save(stages, props.saved);
    await Promise.all([saveList.refresh(), invalidateTenantSettings(queryClient)]);
  };

  return (
    <>
      <StageEditor
        stages={shown}
        onChange={(next) => {
          setStages(
            next.map((stage) => ({
              ...stage,
              inUse: stages.find((old) => old.key === stage.key)?.inUse ?? false,
            })),
          );
        }}
        countOf={(count) => t("lifecycle.customers", { count })}
      />

      <Title order={4} mt="lg">
        {t("lifecycle.automatic")}
      </Title>
      <Group justify="space-between">
        <Text size="sm">{t("lifecycle.newCustomer")}</Text>
        <Select
          w={220}
          aria-label={t("lifecycle.newCustomer")}
          allowDeselect={false}
          value={choices.newCustomerStageId}
          onChange={(value) => {
            if (value !== null) setChoices({ ...choices, newCustomerStageId: value });
          }}
          data={options}
        />
      </Group>
      <Group justify="space-between">
        <Text size="sm">{t("lifecycle.wonLead")}</Text>
        <Select
          w={220}
          aria-label={t("lifecycle.wonLead")}
          allowDeselect={false}
          value={choices.wonCustomerStageId}
          onChange={(value) => {
            if (value !== null) setChoices({ ...choices, wonCustomerStageId: value });
          }}
          data={options}
        />
      </Group>

      <Title order={4} mt="lg">
        {t("lifecycle.labels")}
      </Title>
      <Text size="sm" c="dimmed">
        {t("lifecycle.labelsHint")}
      </Text>
      <Switch
        label={t("comeback.RETURNED")}
        description={t("comeback.RETURNED_why")}
        checked={choices.showReturnedLabel}
        onChange={(event) => {
          setChoices({ ...choices, showReturnedLabel: event.currentTarget.checked });
        }}
      />
      <Switch
        label={t("comeback.RESURRECTED")}
        description={t("comeback.RESURRECTED_why")}
        checked={choices.showResurrectedLabel}
        onChange={(event) => {
          setChoices({ ...choices, showResurrectedLabel: event.currentTarget.checked });
        }}
      />
      <SaveButton
        stages={stages}
        loading={saveList.isPending || saveSettings.isPending}
        onSave={() => {
          void save().then(feedback.saved, feedback.failed);
        }}
      />
    </>
  );
}
