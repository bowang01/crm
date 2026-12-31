import {
  ActionIcon,
  Alert,
  Button,
  Group,
  Loader,
  Modal,
  NumberInput,
  Select,
  Stack,
  Table,
  Text,
  Textarea,
  TextInput,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import dayjs from "dayjs";
import { Plus, RefreshCw, Trash2 } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { FormPanel } from "../shared/ui/FormPanel";
import { useFormPanel } from "../shared/ui/useFormPanel";
import {
  getGetInvoiceFormQueryKey,
  getInvoiceForm,
  useCreateInvoice,
  useGetInvoiceForm,
  useListInvoiceQuoteOptions,
  useGetInvoiceDocument,
  useUpdateInvoice,
} from "../api/generated/endpoints/invoice-controller/invoice-controller";
import type {
  CreateInvoiceRequestTaxMode,
  InvoiceFormResponse,
  InvoiceQuoteOptionResponse,
  InvoiceDocumentResponse,
  InvoiceResponse,
} from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { DateField } from "../shared/DateField";
import { useFormatDay, useFormatMoney } from "../shared/format";
import { invoiceAmounts } from "./invoiceAmounts";
import { refreshInvoices } from "./invoiceCache";
import {
  accountsOf,
  emptyLine,
  type LineValues,
  linesOfQuote,
  isNumber,
  linesOfDocument,
  numberOf,
  openAmount,
  openShare,
  ownForm,
  ownLine,
  taxRatesOf,
  toRequest,
  withAccount,
  withItem,
} from "./invoiceForm";
import { InvoiceFields, InvoiceTable, TotalRow } from "./InvoicePaper";

const TAX_MODES: CreateInvoiceRequestTaxMode[] = ["EXCLUSIVE", "INCLUSIVE", "NO_TAX"];
const MAX_LINES = 100;
/** The form copies its first values, so it never starts from an answer of an earlier visit. */
const FRESH = { query: { staleTime: 0, gcTime: 0 } };

interface InvoiceValues {
  issueDate: string | null;
  dueDate: string | null;
  reference: string;
  brandingThemeId: string | null;
  taxMode: CreateInvoiceRequestTaxMode;
  lines: LineValues[];
}

/** What the form needs to know of a project. */
interface InvoiceProject {
  id: string;
  name: string;
  customer?: { name: string };
}

/**
 * Makes an invoice on a form laid out like Xero's own (docs/adr/0009, "The form"): in Xero, or in the CRM itself
 * for a business without Xero (docs/adr/0014). A quote of the project fills it; the member can change it. The
 * invoice is made as a draft or approved at once.
 */
export function CreateInvoiceModal({
  project,
  onClose,
}: {
  project: InvoiceProject;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const quotes = useListInvoiceQuoteOptions({ projectId: project.id, pageSize: 100 }, FRESH);
  const form = useGetInvoiceForm();
  const first = quotes.data?.items[0];
  const error = quotes.error ?? form.error;
  const { close, panel } = useFormPanel(onClose);
  return (
    <FormPanel panel={panel} title={t("invoice.create")} size="min(1400px, 96vw)">
      {quotes.isFetchedAfterMount && quotes.data !== undefined && first === undefined ? (
        <Alert color="yellow">{t("invoice.noQuotes")}</Alert>
      ) : quotes.isFetchedAfterMount && first !== undefined && form.data !== undefined ? (
        <InvoiceForm
          // Starts again when an admin changes where invoices are made
          key={form.data.source}
          project={project}
          quotes={quotes.data?.items ?? []}
          first={first}
          xero={form.data}
          onClose={close}
        />
      ) : error !== null ? (
        <Alert color="red">{t(apiErrorKey(error))}</Alert>
      ) : (
        <Loader size="sm" aria-label={t("common.loading")} />
      )}
    </FormPanel>
  );
}

/** Changes a draft made in the CRM. A draft in Xero is changed there. */
export function EditInvoiceModal({
  invoice,
  project,
  onClose,
}: {
  invoice: InvoiceResponse;
  project: InvoiceProject;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const quotes = useListInvoiceQuoteOptions({ projectId: project.id, pageSize: 100 }, FRESH);
  const form = useGetInvoiceForm();
  const document = useGetInvoiceDocument(invoice.id, FRESH);
  const error = quotes.error ?? form.error ?? document.error;
  const quote = quotes.data?.items.find((item) => item.id === invoice.quoteId);
  return (
    <Modal opened onClose={onClose} title={t("invoice.editTitle")} size="min(1400px, 96vw)">
      {quotes.isFetchedAfterMount &&
      document.isFetchedAfterMount &&
      quotes.data !== undefined &&
      form.data !== undefined &&
      document.data !== undefined ? (
        <InvoiceForm
          project={project}
          quotes={quote === undefined ? [] : [quote]}
          first={quote ?? withoutQuote(document.data, form.data)}
          xero={ownForm(form.data)}
          draft={document.data}
          onClose={onClose}
        />
      ) : error !== null ? (
        <Alert color="red">{t(apiErrorKey(error))}</Alert>
      ) : (
        <Loader size="sm" aria-label={t("common.loading")} />
      )}
    </Modal>
  );
}

/** Stands in for a quote that can no longer be invoiced, such as one declined later. */
function withoutQuote(
  document: InvoiceDocumentResponse,
  form: InvoiceFormResponse,
): InvoiceQuoteOptionResponse {
  return {
    id: "",
    number: "",
    title: "",
    status: "",
    issueDate: document.issueDate,
    subtotalExclGst: 0,
    totalInclGst: 0,
    gstRate: form.gstRegistered ? 0.15 : 0,
    invoicedExclGst: 0,
    lines: [],
  };
}

function InvoiceForm({
  project,
  quotes,
  first,
  xero,
  draft,
  onClose,
}: {
  project: InvoiceProject;
  quotes: InvoiceQuoteOptionResponse[];
  first: InvoiceQuoteOptionResponse;
  xero: InvoiceFormResponse;
  /** A draft made in the CRM that is changed. */
  draft?: InvoiceDocumentResponse;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatMoney = useFormatMoney();
  const formatDay = useFormatDay();
  const [quoteId, setQuoteId] = useState(first.id);
  const [share, setShare] = useState<number | string>(() => openShare(first));
  const [refreshing, setRefreshing] = useState(false);
  const [sent, setSent] = useState<{ content: string; requestId: string }>();
  const quote = quotes.find((item) => item.id === quoteId) ?? first;
  const taxRates = taxRatesOf(xero);
  const accounts = accountsOf(xero);
  const own = xero.source === "CRM";
  const taxModes = own && !xero.gstRegistered ? (["NO_TAX"] as const) : TAX_MODES;
  const taxModeOf = (mode: CreateInvoiceRequestTaxMode) =>
    taxModes.find((known) => known === mode) ?? "NO_TAX";
  const shows = (field: InvoiceFormResponse["hiddenFields"][number]) =>
    !xero.hiddenFields.includes(field);
  const linesFor = (from: InvoiceQuoteOptionResponse, percent: number, amount?: number) =>
    linesOfQuote(
      xero,
      from,
      percent,
      t("invoice.shareLine", { percent, number: from.number, title: from.title }),
      amount,
    );
  const dueAfter = (day: string) => dayjs(day).add(xero.paymentDays, "day").format("YYYY-MM-DD");

  const form = useForm<InvoiceValues>({
    initialValues:
      draft === undefined
        ? {
            issueDate: xero.issueDate,
            dueDate: dueAfter(xero.issueDate),
            reference: first.number,
            brandingThemeId: xero.brandingThemes[0]?.id ?? null,
            taxMode: taxModeOf("EXCLUSIVE"),
            lines: linesFor(first, openShare(first), openAmount(first)),
          }
        : {
            issueDate: draft.issueDate,
            dueDate: draft.dueDate,
            reference: draft.reference ?? "",
            brandingThemeId: null,
            taxMode: taxModeOf(draft.taxMode),
            lines: linesOfDocument(xero, draft),
          },
    validate: {
      issueDate: (value) => (value === null ? t("invoice.dateRequired") : null),
      dueDate: (value, values) =>
        value === null
          ? t("invoice.dateRequired")
          : values.issueDate !== null && value < values.issueDate
            ? t("invoice.dueBeforeIssue")
            : null,
      lines: {
        description: (value) => (value.trim() === "" ? t("invoice.descriptionRequired") : null),
        quantity: (value) => (isNumber(value) ? null : t("invoice.numberRequired")),
        unitPrice: (value) => (isNumber(value) ? null : t("invoice.numberRequired")),
        discountPercent: (value) =>
          value === "" || (isNumber(value) && numberOf(value) >= 0 && numberOf(value) <= 100)
            ? null
            : t("invoice.numberRequired"),
        accountCode: (value) =>
          accounts.some((account) => account.code === value) ? null : t("invoice.choose"),
        taxType: (value, values) =>
          values.taxMode === "NO_TAX" || taxRates.some((rate) => rate.taxType === value)
            ? null
            : t("invoice.choose"),
      },
    },
  });

  const { lines, taxMode } = form.values;
  const amounts = invoiceAmounts(
    lines.map((line) => ({
      quantity: numberOf(line.quantity),
      unitPrice: numberOf(line.unitPrice),
      discountPercent: numberOf(line.discountPercent),
      taxRate: taxRates.find((rate) => rate.taxType === line.taxType)?.ratePercent ?? 0,
    })),
    taxMode,
  );
  const nothingToInvoice = amounts.subtotal <= 0 || amounts.total <= 0;
  // A draft is already counted as invoiced
  const earlier = quote.invoicedExclGst - (draft?.subtotalExclGst ?? 0);
  const overQuote =
    quote.id === ""
      ? 0
      : Math.round((earlier + amounts.subtotal - quote.subtotalExclGst) * 100) / 100;

  const create = useCreateInvoice({
    mutation: {
      onSuccess: (_, { data }) => {
        notifications.show({
          color: "green",
          message: own
            ? t(data.approve ? "invoice.own.approved" : "invoice.own.saved")
            : t(data.approve ? "invoice.approving" : "invoice.created"),
        });
        void refreshInvoices(queryClient);
        onClose();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
        // After a timeout the invoice may be there all the same
        void refreshInvoices(queryClient);
      },
    },
  });

  const update = useUpdateInvoice({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("invoice.own.saved") });
        void refreshInvoices(queryClient);
        onClose();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
        void refreshInvoices(queryClient);
      },
    },
  });

  const send = (values: InvoiceValues, approve: boolean) => {
    if (values.issueDate === null || values.dueDate === null) return;
    if (draft !== undefined) {
      update.mutate({
        id: draft.id,
        data: {
          issueDate: values.issueDate,
          dueDate: values.dueDate,
          reference: values.reference.trim() || undefined,
          taxMode: values.taxMode,
          lines: values.lines.map((line) => ownLine(line)),
          version: draft.version,
        },
      });
      return;
    }
    const invoice = {
      source: xero.source,
      projectId: project.id,
      quoteId: quote.id,
      issueDate: values.issueDate,
      dueDate: values.dueDate,
      reference: values.reference.trim() || undefined,
      brandingThemeId: xero.brandingThemes.find((theme) => theme.id === values.brandingThemeId)?.id,
      taxMode: values.taxMode,
      approve,
      lines: values.lines.map((line) => toRequest(line, xero)),
    };
    // The same invoice sent again keeps its id, so the server makes it once
    const content = JSON.stringify(invoice);
    const request = sent?.content === content ? sent : { content, requestId: crypto.randomUUID() };
    setSent(request);
    create.mutate({ data: { requestId: request.requestId, ...invoice } });
  };

  const confirmApproval = form.onSubmit((values) => {
    modals.openConfirmModal({
      title: t("invoice.approveTitle"),
      children: (
        <Text size="sm">
          {t(own ? "invoice.own.approveText" : "invoice.approveText", {
            total: formatMoney(amounts.total),
            customer: project.customer?.name ?? project.name,
          })}
        </Text>
      ),
      labels: { confirm: t("invoice.approve"), cancel: t("common.cancel") },
      onConfirm: () => {
        send(values, true);
      },
    });
  });

  const chooseQuote = (id: string | null) => {
    const chosen = quotes.find((item) => item.id === id);
    if (chosen === undefined) return;
    const open = openShare(chosen);
    if (form.values.reference === quote.number) {
      form.setFieldValue("reference", chosen.number);
    }
    setQuoteId(chosen.id);
    setShare(open);
    form.setFieldValue("lines", linesFor(chosen, open, openAmount(chosen)));
  };

  const changeShare = (value: number | string) => {
    setShare(value);
    if (typeof value === "number" && value > 0 && value <= 100) {
      form.setFieldValue("lines", linesFor(quote, value));
    }
  };

  const changeIssueDate = (day: string | null) => {
    // The due date follows until the member chooses one
    if (day !== null && form.values.issueDate !== null) {
      if (form.values.dueDate === dueAfter(form.values.issueDate)) {
        form.setFieldValue("dueDate", dueAfter(day));
      }
    }
    form.setFieldValue("issueDate", day);
  };

  const refreshLists = async () => {
    setRefreshing(true);
    try {
      queryClient.setQueryData(
        getGetInvoiceFormQueryKey(),
        await getInvoiceForm({ refresh: true }),
      );
    } catch (error) {
      notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    } finally {
      setRefreshing(false);
    }
  };

  const setLine = (index: number, line: LineValues) => {
    form.setFieldValue(`lines.${index}`, line);
  };

  return (
    <form
      noValidate
      onSubmit={form.onSubmit((values) => {
        send(values, false);
      })}
    >
      <Stack gap="md">
        {xero.problem !== undefined && (
          <Alert color="yellow">
            {t(
              xero.problem === "RECONNECT_NEEDED"
                ? "invoice.listsReconnect"
                : xero.taxRates.length > 0
                  ? "invoice.listsOld"
                  : "invoice.listsUnavailable",
            )}
          </Alert>
        )}
        {!accounts.some((account) => account.code === xero.salesAccountCode) && (
          <Alert color="yellow">
            {t("invoice.defaultAccountMissing", { code: xero.salesAccountCode })}
          </Alert>
        )}
        {own && xero.bankAccountMissing && (
          <Alert color="yellow">{t("invoice.own.noBankAccount")}</Alert>
        )}
        {draft === undefined && (
          <Group align="flex-end" gap="sm">
            <Select
              label={t("invoice.quote")}
              allowDeselect={false}
              flex={1}
              miw={260}
              value={quote.id}
              onChange={chooseQuote}
              data={quotes.map((item) => ({
                value: item.id,
                label: `${item.number} · ${item.title} · ${formatMoney(item.totalInclGst)} · ${formatDay(item.issueDate)}`,
              }))}
            />
            <NumberInput
              label={t("invoice.share")}
              w={180}
              min={0.01}
              max={100}
              decimalScale={2}
              suffix="%"
              value={share}
              onChange={changeShare}
            />
            {!own && (
              <Button
                variant="default"
                leftSection={<RefreshCw size={16} />}
                loading={refreshing}
                onClick={() => void refreshLists()}
              >
                {t("invoice.refreshLists")}
              </Button>
            )}
          </Group>
        )}
        {draft === undefined && (
          <Text size="xs" c="dimmed">
            {t("invoice.shareHint")}
          </Text>
        )}

        <InvoiceFields>
          <TextInput label={t("invoice.contact")} readOnly value={project.customer?.name ?? ""} />
          <DateField
            label={t("invoice.issueDate")}
            clearable={false}
            {...form.getInputProps("issueDate")}
            onChange={changeIssueDate}
          />
          <DateField
            label={t("invoice.dueDate")}
            clearable={false}
            minDate={form.values.issueDate ?? undefined}
            {...form.getInputProps("dueDate")}
          />
          <TextInput
            label={t("invoice.number")}
            readOnly
            value={t(own ? "invoice.own.numberAtApproval" : "invoice.numberByXero")}
          />
          {shows("REFERENCE") && (
            <TextInput
              label={t("invoice.reference")}
              maxLength={255}
              {...form.getInputProps("reference")}
            />
          )}
          {shows("BRANDING_THEME") && (
            <Select
              label={t("invoice.brandingTheme")}
              allowDeselect={false}
              disabled={xero.brandingThemes.length === 0}
              data={xero.brandingThemes.map((theme) => ({ value: theme.id, label: theme.name }))}
              {...form.getInputProps("brandingThemeId")}
            />
          )}
          <TextInput label={t("invoice.currency")} readOnly value={xero.currency} />
          <Select
            label={t("invoice.tax")}
            allowDeselect={false}
            data={taxModes.map((mode) => ({ value: mode, label: t(`invoice.taxMode.${mode}`) }))}
            {...form.getInputProps("taxMode")}
          />
        </InvoiceFields>

        <InvoiceTable
          editable
          hidden={xero.hiddenFields}
          tracking={xero.trackingCategories.map((category) => category.name)}
          currency={xero.currency}
        >
          {lines.map((line, index) => (
            <Table.Tr key={line.key}>
              {shows("ITEM") && (
                <Table.Td>
                  <Select
                    variant="unstyled"
                    searchable
                    clearable
                    aria-label={t("invoice.item")}
                    data={xero.items.map((item) => ({
                      value: item.code,
                      label: item.name === "" ? item.code : `${item.code}: ${item.name}`,
                    }))}
                    comboboxProps={{ width: 260, position: "bottom-start" }}
                    value={line.itemCode}
                    onChange={(code) => {
                      setLine(index, withItem(line, code, xero, quote.gstRate));
                    }}
                  />
                </Table.Td>
              )}
              <Table.Td>
                <Textarea
                  variant="unstyled"
                  autosize
                  minRows={1}
                  maxLength={4000}
                  aria-label={t("invoice.description")}
                  {...form.getInputProps(`lines.${index}.description`)}
                />
              </Table.Td>
              <Table.Td>
                <NumberInput
                  variant="unstyled"
                  hideControls
                  min={0}
                  max={9_999_999}
                  decimalScale={4}
                  styles={{ input: { textAlign: "right" } }}
                  aria-label={t("invoice.quantity")}
                  {...form.getInputProps(`lines.${index}.quantity`)}
                />
              </Table.Td>
              <Table.Td>
                <NumberInput
                  variant="unstyled"
                  hideControls
                  max={9_999_999_999}
                  decimalScale={4}
                  thousandSeparator=","
                  styles={{ input: { textAlign: "right" } }}
                  aria-label={t("invoice.price")}
                  {...form.getInputProps(`lines.${index}.unitPrice`)}
                />
              </Table.Td>
              {shows("DISCOUNT") && (
                <Table.Td>
                  <NumberInput
                    variant="unstyled"
                    hideControls
                    min={0}
                    max={100}
                    decimalScale={2}
                    suffix="%"
                    styles={{ input: { textAlign: "right" } }}
                    aria-label={t("invoice.discount")}
                    {...form.getInputProps(`lines.${index}.discountPercent`)}
                  />
                </Table.Td>
              )}
              {shows("ACCOUNT") && (
                <Table.Td>
                  <Select
                    variant="unstyled"
                    searchable
                    allowDeselect={false}
                    aria-label={t("invoice.account")}
                    data={accounts.map((account) => ({
                      value: account.code,
                      label:
                        account.name === "" ? account.code : `${account.code} - ${account.name}`,
                    }))}
                    comboboxProps={{ width: 260, position: "bottom-start" }}
                    {...form.getInputProps(`lines.${index}.accountCode`)}
                    onChange={(code: string | null) => {
                      setLine(index, withAccount(line, code, xero, quote.gstRate));
                    }}
                  />
                </Table.Td>
              )}
              {shows("TAX_RATE") && (
                <Table.Td>
                  <Select
                    variant="unstyled"
                    allowDeselect={false}
                    disabled={taxMode === "NO_TAX"}
                    aria-label={t("invoice.taxRate")}
                    data={taxRates.map((rate) => ({ value: rate.taxType, label: rate.name }))}
                    comboboxProps={{ width: 220, position: "bottom-start" }}
                    {...form.getInputProps(`lines.${index}.taxType`)}
                    {...(taxMode === "NO_TAX" ? { value: null } : {})}
                  />
                </Table.Td>
              )}
              {shows("TAX_AMOUNT") && (
                <Table.Td ta="right">{formatMoney(amounts.lines[index]?.gst ?? 0)}</Table.Td>
              )}
              {shows("TRACKING") &&
                xero.trackingCategories.map((category) => (
                  <Table.Td key={category.id}>
                    <Select
                      variant="unstyled"
                      searchable
                      clearable
                      aria-label={category.name}
                      data={category.options.map((option) => ({
                        value: option.id,
                        label: option.name,
                      }))}
                      comboboxProps={{ width: 200, position: "bottom-start" }}
                      value={line.tracking[category.id] ?? null}
                      onChange={(option) => {
                        setLine(index, {
                          ...line,
                          tracking: { ...line.tracking, [category.id]: option },
                        });
                      }}
                    />
                  </Table.Td>
                ))}
              <Table.Td ta="right">{formatMoney(amounts.lines[index]?.amount ?? 0)}</Table.Td>
              <Table.Td>
                <ActionIcon
                  aria-label={t("invoice.removeLine")}
                  disabled={lines.length === 1}
                  onClick={() => {
                    form.removeListItem("lines", index);
                  }}
                >
                  <Trash2 size={16} />
                </ActionIcon>
              </Table.Td>
            </Table.Tr>
          ))}
        </InvoiceTable>

        <Group justify="space-between" align="flex-start">
          <Button
            variant="default"
            size="xs"
            leftSection={<Plus size={14} />}
            disabled={lines.length >= MAX_LINES}
            onClick={() => {
              form.insertListItem("lines", emptyLine(xero, quote.gstRate));
            }}
          >
            {t("invoice.addRow")}
          </Button>
          <Stack gap={6} align="flex-end">
            <TotalRow label={t("invoice.subtotal")} amount={amounts.subtotal} />
            <TotalRow label={t("invoice.totalGst")} amount={amounts.gst} />
            <TotalRow label={t("invoice.total")} amount={amounts.total} strong />
          </Stack>
        </Group>

        {overQuote > 0 && (
          <Alert color="yellow">
            {t(earlier > 0 ? "invoice.overQuoteWithEarlier" : "invoice.overQuote", {
              over: formatMoney(overQuote),
              earlier: formatMoney(earlier),
            })}
          </Alert>
        )}
        <Text size="xs" c="dimmed">
          {t(own ? "invoice.own.hint" : "invoice.privacy")}
        </Text>
        <Group justify="flex-end">
          <Button variant="default" onClick={onClose}>
            {t("common.cancel")}
          </Button>
          <Button
            type="submit"
            variant="light"
            loading={(create.isPending && !create.variables.data.approve) || update.isPending}
            disabled={nothingToInvoice || create.isPending || update.isPending}
          >
            {t("invoice.saveDraft")}
          </Button>
          {draft === undefined && (
            <Button
              loading={create.isPending && create.variables.data.approve}
              disabled={nothingToInvoice || create.isPending}
              onClick={() => {
                confirmApproval();
              }}
            >
              {t("invoice.approve")}
            </Button>
          )}
        </Group>
      </Stack>
    </form>
  );
}
