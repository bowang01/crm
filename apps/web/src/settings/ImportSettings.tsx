import {
  Alert,
  Anchor,
  Button,
  FileInput,
  Group,
  Loader,
  Select,
  Stack,
  Table,
  Text,
  TextInput,
  Title,
} from "@mantine/core";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { Upload } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { MemberSelect } from "../customers/MemberSelect";
import {
  getListImportsQueryKey,
  importCustomers,
  useListImports,
} from "../api/generated/endpoints/import-job-controller/import-job-controller";
import { useListLeadSources } from "../api/generated/endpoints/lead-source-controller/lead-source-controller";
import type { ImportJobResponse } from "../api/generated/model";
import { ApiError, apiErrorKey } from "../api/http";
import { useFormatDateTime } from "../shared/format";
import { useIsDemo } from "../shared/permissions/useMay";

const MAX_BYTES = 2 * 1024 * 1024;
const TEMPLATE =
  "name,company_name,job_title,phone,email,address_line1,address_line2,suburb,city,postcode,remark\n";
const ERROR_CODES = ["REQUIRED", "INVALID_VALUE", "DUPLICATE_EMAIL", "VALIDATION_FAILED"] as const;

/** Adds customers from a CSV file; one source for the whole file. Rows that fail are listed and skipped. */
export function ImportSettings() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatDateTime = useFormatDateTime();
  // The demo business takes no uploads (docs/adr/0024)
  const demo = useIsDemo();
  const sources = useListLeadSources({ active: true, pageSize: 100 });
  const history = useListImports({ pageSize: 10 });
  const [file, setFile] = useState<File | null>(null);
  const [sourceId, setSourceId] = useState<string | null>(null);
  const [sourceDetail, setSourceDetail] = useState("");
  const [ownerId, setOwnerId] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState<ImportJobResponse>();

  const errorText = (code: string) =>
    (ERROR_CODES as readonly string[]).includes(code)
      ? t(`import.codes.${code as (typeof ERROR_CODES)[number]}`)
      : code;

  const start = async () => {
    if (file === null) return;
    if (file.size > MAX_BYTES) {
      notifications.show({ color: "red", message: t("import.tooBig") });
      return;
    }
    setBusy(true);
    setResult(undefined);
    try {
      const job = await importCustomers(
        { file },
        {
          // The source is optional
          ...(sourceId === null ? {} : { sourceId }),
          ...(sourceDetail.trim() ? { sourceDetail: sourceDetail.trim() } : {}),
          ...(ownerId ? { ownerId } : {}),
        },
      );
      setResult(job);
      setFile(null);
      // New customers show in the lists and the home figures
      void queryClient.invalidateQueries();
      void queryClient.invalidateQueries({ queryKey: getListImportsQueryKey() });
    } catch (error) {
      notifications.show({
        color: "red",
        message: error instanceof ApiError ? t(apiErrorKey(error)) : t("errors.UNKNOWN"),
      });
    } finally {
      setBusy(false);
    }
  };

  return (
    <Stack gap="md">
      <Title order={3}>{t("import.title")}</Title>
      <Text size="sm" c="dimmed">
        {t("import.hint")}
      </Text>
      <Anchor
        size="sm"
        href={`data:text/csv;charset=utf-8,${encodeURIComponent(TEMPLATE)}`}
        download="customers-template.csv"
      >
        {t("import.template")}
      </Anchor>
      <FileInput
        label={t("import.file")}
        accept=".csv,text/csv"
        placeholder={t("import.choose")}
        description={demo ? t("demo.uploadsOff") : undefined}
        disabled={demo}
        clearable
        value={file}
        onChange={setFile}
      />
      <Select
        label={t("customer.source")}
        description={t("import.sourceHint")}
        data={(sources.data?.items ?? []).map((source) => ({
          value: source.id,
          label: source.name,
        }))}
        value={sourceId}
        onChange={setSourceId}
        searchable
        clearable
      />
      <TextInput
        label={t("customer.sourceDetail")}
        description={t("customer.sourceDetailHint")}
        maxLength={300}
        value={sourceDetail}
        onChange={(event) => {
          setSourceDetail(event.currentTarget.value);
        }}
      />
      <MemberSelect
        label={t("customer.owner")}
        description={t("import.ownerHint")}
        reach="CREATE"
        clearable
        value={ownerId}
        onChange={setOwnerId}
      />
      <Group>
        <Button
          leftSection={<Upload size={16} />}
          disabled={file === null}
          loading={busy}
          onClick={() => {
            void start();
          }}
        >
          {t("import.start")}
        </Button>
      </Group>
      {result && (
        <Alert color={result.failedRows === 0 ? "teal" : "orange"} title={t("import.done")}>
          <Text size="sm">
            {t("import.summary", { imported: result.importedRows, failed: result.failedRows })}
          </Text>
          {result.errors.length > 0 && (
            <Table.ScrollContainer minWidth={400} type="native">
              <Table mt="sm" verticalSpacing={2}>
                <Table.Thead>
                  <Table.Tr>
                    <Table.Th>{t("import.row")}</Table.Th>
                    <Table.Th>{t("import.field")}</Table.Th>
                    <Table.Th>{t("import.problem")}</Table.Th>
                  </Table.Tr>
                </Table.Thead>
                <Table.Tbody>
                  {result.errors.map((error) => (
                    <Table.Tr key={`${error.row}-${error.field}-${error.code}`}>
                      <Table.Td>{error.row}</Table.Td>
                      <Table.Td>{error.field}</Table.Td>
                      <Table.Td>{errorText(error.code)}</Table.Td>
                    </Table.Tr>
                  ))}
                </Table.Tbody>
              </Table>
            </Table.ScrollContainer>
          )}
          {result.failedRows > result.errors.length && (
            <Text size="xs" mt="xs">
              {t("import.moreErrors", { shown: result.errors.length, total: result.failedRows })}
            </Text>
          )}
        </Alert>
      )}
      <Title order={4}>{t("import.history")}</Title>
      {history.isPending && <Loader size="sm" />}
      {history.isError && <Alert color="red">{t(apiErrorKey(history.error))}</Alert>}
      {history.isSuccess && history.data.items.length === 0 && (
        <Text c="dimmed">{t("common.empty")}</Text>
      )}
      {history.isSuccess && history.data.items.length > 0 && (
        <Table.ScrollContainer minWidth={400} type="native">
          <Table verticalSpacing="xs">
            <Table.Thead>
              <Table.Tr>
                <Table.Th>{t("import.file")}</Table.Th>
                <Table.Th>{t("import.when")}</Table.Th>
                <Table.Th>{t("import.imported")}</Table.Th>
                <Table.Th>{t("import.failed")}</Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {history.data.items.map((job) => (
                <Table.Tr key={job.id}>
                  <Table.Td>{job.fileName}</Table.Td>
                  <Table.Td>{job.completedAt ? formatDateTime(job.completedAt) : ""}</Table.Td>
                  <Table.Td>{job.importedRows}</Table.Td>
                  <Table.Td>{job.failedRows}</Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      )}
    </Stack>
  );
}
