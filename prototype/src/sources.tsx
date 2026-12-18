import {
  ActionIcon,
  Badge,
  Button,
  Code,
  CopyButton,
  Menu,
  SegmentedControl,
  Switch,
  Table,
  Text,
  TextInput,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { Ellipsis, Plus } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { FormModal, useRules } from "./forms";
import { type LeadSource, SOURCE_KINDS } from "./model";
import { useStore } from "./store";
import { toast } from "./toast";
import { Muted, Panel } from "./ui";

// Where leads come from. Website forms and platforms deliver enquiries to the pool by themselves;
// the other sources are chosen by hand when a lead or contact is added.

/** Pretended: the real product gives each source its own form code or forwarding address. */
function Connection({ source }: { source: LeadSource }) {
  const { t } = useTranslation();
  const { tenant } = useStore();
  if (source.kind === "MANUAL") return null;
  const value =
    source.kind === "WEBSITE"
      ? `<script src="https://forms.crm.example/${tenant.id}/${source.id}.js"></script>`
      : `leads-${tenant.id}-${source.id}@in.crm.example`;
  return (
    <div className="row-sub">
      <span>{t(`sources.connect.${source.kind}`)}</span>
      <Code>{value}</Code>
      <CopyButton value={value}>
        {({ copied, copy }) => (
          <Button size="compact-xs" variant="default" onClick={copy}>
            {t(copied ? "sources.copied" : "sources.copy")}
          </Button>
        )}
      </CopyButton>
    </div>
  );
}

function SourceModal({ source, onClose }: { source?: LeadSource; onClose: () => void }) {
  const { t } = useTranslation();
  const rules = useRules();
  const { sources, saveSource } = useStore();
  const isTaken = (name: string) =>
    sources.some((s) => s.id !== source?.id && s.name.toLowerCase() === name.trim().toLowerCase());
  const form = useForm({
    initialValues: {
      name: source?.name ?? "",
      kind: source?.kind ?? "MANUAL",
      thirdParty: source?.thirdParty ?? false,
    },
    validate: {
      name: (value) => rules.required(value) ?? (isTaken(value) ? t("sources.taken") : null),
    },
  });
  return (
    <FormModal
      title={t(source ? "sources.edit" : "sources.add")}
      onClose={onClose}
      onSubmit={form.onSubmit((v) => {
        saveSource({ id: source?.id ?? "", active: source?.active ?? true, ...v, name: v.name.trim() });
        toast.success(t("sources.saved"));
        onClose();
      })}
    >
      <TextInput label={t("common.name")} required maxLength={40} {...form.getInputProps("name")} />
      <div>
        <Text size="sm" fw={500} mb={4}>
          {t("sources.kind")}
        </Text>
        <SegmentedControl
          fullWidth
          // A source in use keeps its kind: its leads arrived that way.
          disabled={Boolean(source)}
          value={form.values.kind}
          onChange={(value) => {
            form.setFieldValue("kind", value as LeadSource["kind"]);
            if (value === "PLATFORM") form.setFieldValue("thirdParty", true);
          }}
          data={SOURCE_KINDS.map((value) => ({ value, label: t(`sources.kinds.${value}`) }))}
        />
        <Text size="xs" c="dimmed" mt={4}>
          {t(`sources.kindHint.${form.values.kind}`)}
        </Text>
      </div>
      <Switch
        label={t("sources.thirdParty")}
        description={t("sources.thirdPartyHint")}
        {...form.getInputProps("thirdParty", { type: "checkbox" })}
      />
    </FormModal>
  );
}

export function SourceSettings() {
  const { t } = useTranslation();
  const { sources, sourceUse, saveSource, deleteSource } = useStore();
  const [dialog, setDialog] = useState<{ source?: LeadSource }>();
  return (
    <Panel
      title={t("settings.sources")}
      count={sources.length}
      extra={
        <Button size="xs" leftSection={<Plus size={14} />} onClick={() => setDialog({})}>
          {t("sources.add")}
        </Button>
      }
    >
      <Text size="sm" c="dimmed" mb="md">
        {t("sources.intro")}
      </Text>
      <Table verticalSpacing="sm">
        <Table.Thead>
          <Table.Tr>
            <Table.Th>{t("common.name")}</Table.Th>
            <Table.Th>{t("sources.kind")}</Table.Th>
            <Table.Th>{t("privacy.label")}</Table.Th>
            <Table.Th>{t("sources.used")}</Table.Th>
            <Table.Th>{t("common.status")}</Table.Th>
            <Table.Th w={48} />
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody>
          {sources.map((s) => {
            const used = sourceUse(s.id);
            return (
              <Table.Tr key={s.id} opacity={s.active ? undefined : 0.6}>
                <Table.Td>
                  <strong>{s.name}</strong>
                  <Connection source={s} />
                </Table.Td>
                <Table.Td>{t(`sources.kinds.${s.kind}`)}</Table.Td>
                <Table.Td>
                  {s.thirdParty ? (
                    <Badge color="yellow">{t("privacy.PENDING")}</Badge>
                  ) : (
                    <Muted>{t("privacy.NOT_REQUIRED")}</Muted>
                  )}
                </Table.Td>
                <Table.Td>{t("sources.records", { count: used })}</Table.Td>
                <Table.Td>
                  <Badge color={s.active ? "teal" : "gray"}>
                    {t(s.active ? "sources.active" : "sources.hidden")}
                  </Badge>
                </Table.Td>
                <Table.Td>
                  <Menu position="bottom-end">
                    <Menu.Target>
                      <ActionIcon
                        variant="subtle"
                        color="gray"
                        aria-label={t("members.actions", { name: s.name })}
                      >
                        <Ellipsis size={18} />
                      </ActionIcon>
                    </Menu.Target>
                    <Menu.Dropdown>
                      <Menu.Item onClick={() => setDialog({ source: s })}>
                        {t("common.edit")}
                      </Menu.Item>
                      <Menu.Item
                        onClick={() => {
                          saveSource({ ...s, active: !s.active });
                          toast.success(t("sources.saved"));
                        }}
                      >
                        {t(s.active ? "sources.hide" : "sources.show")}
                      </Menu.Item>
                      <Menu.Item
                        color="red"
                        onClick={() => {
                          if (used > 0) {
                            toast.warning(t("sources.inUse"));
                            return;
                          }
                          deleteSource(s.id);
                          toast.success(t("sources.deleted"));
                        }}
                      >
                        {t("common.delete")}
                      </Menu.Item>
                    </Menu.Dropdown>
                  </Menu>
                </Table.Td>
              </Table.Tr>
            );
          })}
        </Table.Tbody>
      </Table>
      {dialog && <SourceModal source={dialog.source} onClose={() => setDialog(undefined)} />}
    </Panel>
  );
}
