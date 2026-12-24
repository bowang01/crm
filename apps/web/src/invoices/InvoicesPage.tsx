import { Alert, Anchor, Badge, Button, Group, Stack, Tabs, Text } from "@mantine/core";
import { notifications } from "@mantine/notifications";
import { keepPreviousData } from "@tanstack/react-query";
import { Download } from "lucide-react";
import { DataTable } from "mantine-datatable";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, useSearchParams } from "react-router";
import {
  listAllInvoices,
  useGetInvoiceCounts,
  useListAllInvoices,
} from "../api/generated/endpoints/invoice-controller/invoice-controller";
import type { InvoiceListItemResponse, InvoiceResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDay, useFormatMoney } from "../shared/format";
import { fromLaptop, fromTablet } from "../shared/responsive";
import { PageHeader } from "../shared/ui/PageHeader";
import { toCsv } from "../work/csv";
import { InvoiceActions } from "./InvoiceActions";
import { InvoiceDocumentModal } from "./InvoiceDocumentModal";
import { InvoiceStatusBadge } from "./InvoiceStatusBadge";
import { hasAmountDue } from "./statusChanges";

const PAGE_SIZE = 20;
/** Xero's tabs, without Repeating: the CRM does not make repeating invoices. */
const TABS = ["DRAFT", "SUBMITTED", "AUTHORISED", "PAID"] as const;
type Tab = (typeof TABS)[number];

/** The invoices made from the projects the member may open, in the tabs of Xero. */
export function InvoicesPage() {
  const { t } = useTranslation();
  const [params, setParams] = useSearchParams();
  const tab = TABS.find((value) => value === params.get("status"));
  const counts = useGetInvoiceCounts().data;
  const countOf: Partial<Record<Tab, number | undefined>> = {
    DRAFT: counts?.draft,
    SUBMITTED: counts?.submitted,
    AUTHORISED: counts?.authorised,
  };
  return (
    <Stack gap="lg">
      <PageHeader
        title={t("invoice.title")}
        description={t("invoice.pageHint")}
        actions={<ExportButton status={tab} />}
      />
      <Tabs
        value={tab ?? "ALL"}
        onChange={(value) => {
          setParams(value === null || value === "ALL" ? {} : { status: value }, { replace: true });
        }}
      >
        <Tabs.List>
          <Tabs.Tab value="ALL">{t("invoice.all")}</Tabs.Tab>
          {TABS.map((value) => (
            <Tabs.Tab
              key={value}
              value={value}
              rightSection={
                countOf[value] ? (
                  <Badge size="sm" variant="light">
                    {countOf[value]}
                  </Badge>
                ) : undefined
              }
            >
              {t(`invoice.status.${value}`)}
            </Tabs.Tab>
          ))}
        </Tabs.List>
      </Tabs>
      <InvoiceTable key={tab ?? "ALL"} status={tab} />
    </Stack>
  );
}

/** Saves every invoice of the tab as a CSV file, for the accountant. */
function ExportButton({ status }: { status: Tab | undefined }) {
  const { t } = useTranslation();
  const [exporting, setExporting] = useState(false);
  const save = async () => {
    setExporting(true);
    try {
      const items: InvoiceListItemResponse[] = [];
      for (let page = 1; ; page += 1) {
        const answer = await listAllInvoices({
          ...(status === undefined ? {} : { status }),
          page,
          pageSize: 100,
        });
        items.push(...answer.items);
        if (answer.items.length === 0 || items.length >= answer.total) break;
      }
      const csv = toCsv([
        [
          t("invoice.numberShort"),
          t("invoice.statusTitle"),
          t("invoice.project"),
          t("invoice.contact"),
          t("invoice.issueDate"),
          t("invoice.dueDate"),
          t("invoice.subtotal"),
          t("invoice.totalGst"),
          t("invoice.total"),
          t("invoice.paid"),
          t("invoice.stillDue"),
        ],
        ...items.map(({ invoice, projectName, customerName }) => [
          invoice.invoiceNumber ?? "",
          t(`invoice.status.${invoice.status}`),
          projectName ?? "",
          customerName ?? "",
          invoice.issueDate,
          invoice.dueDate,
          ...[
            invoice.subtotalExclGst,
            invoice.gstAmount,
            invoice.totalInclGst,
            invoice.amountPaid,
            hasAmountDue(invoice) ? invoice.amountDue : 0,
          ].map((amount) => amount.toFixed(2)),
        ]),
      ]);
      const url = URL.createObjectURL(new Blob([csv], { type: "text/csv" }));
      const link = document.createElement("a");
      link.href = url;
      link.download = `${t("invoice.title")}.csv`;
      link.click();
      URL.revokeObjectURL(url);
    } catch (error) {
      notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    } finally {
      setExporting(false);
    }
  };
  return (
    <Button
      variant="default"
      leftSection={<Download size={16} />}
      loading={exporting}
      onClick={() => void save()}
    >
      {t("invoice.export")}
    </Button>
  );
}

function InvoiceTable({ status }: { status: Tab | undefined }) {
  const { t } = useTranslation();
  const formatMoney = useFormatMoney();
  const formatDay = useFormatDay();
  const [page, setPage] = useState(1);
  const [shown, setShown] = useState<InvoiceResponse>();
  const invoices = useListAllInvoices(
    { ...(status === undefined ? {} : { status }), page, pageSize: PAGE_SIZE },
    {
      query: {
        placeholderData: keepPreviousData,
        refetchInterval: ({ state }) =>
          state.data?.items.some(({ invoice }) => invoice.status === "CREATING") ? 3000 : false,
      },
    },
  );
  // The last invoice of the last page moved to another tab
  const lastPage = Math.max(1, Math.ceil((invoices.data?.total ?? 0) / PAGE_SIZE));
  if (invoices.data !== undefined && !invoices.isPlaceholderData && page > lastPage) {
    setPage(lastPage);
  }

  // A reload that fails keeps the rows, and with them an open dialog
  if (invoices.isError && invoices.data === undefined) {
    return (
      <Alert color="red">
        <Group justify="space-between">
          {t(apiErrorKey(invoices.error))}
          <Button size="xs" variant="default" onClick={() => void invoices.refetch()}>
            {t("common.retry")}
          </Button>
        </Group>
      </Alert>
    );
  }
  return (
    <>
      <DataTable<InvoiceListItemResponse>
        withTableBorder
        borderRadius="lg"
        minHeight={invoices.data?.items.length ? undefined : 180}
        fetching={invoices.isFetching}
        loadingText={t("common.loading")}
        noRecordsText={t("invoice.empty")}
        idAccessor="invoice.id"
        records={invoices.data?.items ?? []}
        totalRecords={invoices.data?.total ?? 0}
        recordsPerPage={PAGE_SIZE}
        page={page}
        onPageChange={setPage}
        columns={[
          {
            accessor: "invoice.invoiceNumber",
            title: t("invoice.numberShort"),
            render: ({ invoice }) => (
              <Anchor
                component="button"
                type="button"
                size="sm"
                fw={600}
                onClick={() => {
                  setShown(invoice);
                }}
              >
                {invoice.invoiceNumber ?? t("invoice.withoutNumber")}
              </Anchor>
            ),
          },
          {
            accessor: "projectName",
            title: t("invoice.project"),
            render: ({ invoice, projectName, customerName }) => (
              <div>
                {projectName !== undefined && invoice.projectId !== undefined ? (
                  <Text component={Link} to={`/projects/${invoice.projectId}`} size="sm">
                    {projectName}
                  </Text>
                ) : (
                  <Text size="sm" c="dimmed">
                    {t("invoice.projectDeleted")}
                  </Text>
                )}
                {customerName !== undefined && (
                  <Text size="xs" c="dimmed">
                    {customerName}
                  </Text>
                )}
              </div>
            ),
          },
          {
            accessor: "invoice.status",
            title: t("invoice.statusTitle"),
            render: ({ invoice }) => <InvoiceStatusBadge invoice={invoice} />,
          },
          {
            accessor: "invoice.issueDate",
            title: t("invoice.issueDate"),
            visibleMediaQuery: fromLaptop,
            render: ({ invoice }) => formatDay(invoice.issueDate),
          },
          {
            accessor: "invoice.dueDate",
            title: t("invoice.dueDate"),
            visibleMediaQuery: fromTablet,
            render: ({ invoice }) => formatDay(invoice.dueDate),
          },
          {
            accessor: "invoice.amountPaid",
            title: t("invoice.paid"),
            textAlign: "right",
            visibleMediaQuery: fromLaptop,
            render: ({ invoice }) => formatMoney(invoice.amountPaid),
          },
          {
            accessor: "invoice.amountDue",
            title: t("invoice.stillDue"),
            textAlign: "right",
            visibleMediaQuery: fromTablet,
            render: ({ invoice }) => formatMoney(hasAmountDue(invoice) ? invoice.amountDue : 0),
          },
          {
            accessor: "invoice.totalInclGst",
            title: t("invoice.total"),
            textAlign: "right",
            render: ({ invoice }) => formatMoney(invoice.totalInclGst),
          },
          {
            accessor: "actions",
            title: "",
            textAlign: "right",
            render: ({ invoice, projectName, customerName }) => (
              <InvoiceActions
                invoice={invoice}
                project={
                  projectName !== undefined && invoice.projectId !== undefined
                    ? {
                        id: invoice.projectId,
                        name: projectName,
                        ...(customerName === undefined ? {} : { customer: { name: customerName } }),
                      }
                    : undefined
                }
              />
            ),
          },
        ]}
      />
      {shown !== undefined && (
        <InvoiceDocumentModal
          invoice={shown}
          onClose={() => {
            setShown(undefined);
          }}
        />
      )}
    </>
  );
}
