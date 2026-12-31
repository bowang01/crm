import {
  ActionIcon,
  Alert,
  Button,
  Group,
  Loader,
  NumberInput,
  Select,
  SimpleGrid,
  Stack,
  Table,
  Text,
  TextInput,
  Textarea,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { useDebouncedValue } from "@mantine/hooks";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import dayjs from "dayjs";
import { Info, Plus, Trash2 } from "lucide-react";
import { useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { FormPanel } from "../shared/ui/FormPanel";
import { useFormPanel } from "../shared/ui/useFormPanel";
import { useNavigate } from "react-router";
import { useListQuotePackages } from "../api/generated/endpoints/quote-package-controller/quote-package-controller";
import { useCreateQuote } from "../api/generated/endpoints/quote-controller/quote-controller";
import { useListServices } from "../api/generated/endpoints/service-item-controller/service-item-controller";
import {
  useGetBillingSettings,
  useGetCompanyProfile,
} from "../api/generated/endpoints/tenant-settings-controller/tenant-settings-controller";
import type { LeadResponse, ServiceItemResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useSelectState } from "../customers/selectState";
import { DateField } from "../shared/DateField";
import { useFormatMoney, useFormatPercent, useMoneyInputProps, useToday } from "../shared/format";
import { refreshQuotes } from "./quoteCache";
import { GST_RATE, quoteAmounts } from "./quoteAmounts";

const MAX_LINES = 100;
const SERVICE_OPTIONS = 20;
const MAX_VALID_DAYS = 365;

interface LineValues {
  key: string;
  serviceId: string | null;
  description: string;
  quantity: number | string;
  unitPrice: number | string;
}

function newLine(values: Partial<LineValues> = {}): LineValues {
  return {
    key: crypto.randomUUID(),
    serviceId: null,
    description: "",
    quantity: 1,
    unitPrice: "",
    ...values,
  };
}

/**
 * Writes and sends a quote on an open lead: from a standard quote, from the price list or line by line.
 * Once sent it cannot change; the lead takes its total excluding GST.
 */
export function QuoteBuilderModal({ lead, onClose }: { lead: LeadResponse; onClose: () => void }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const today = useToday()();
  const formatMoney = useFormatMoney();
  const moneyInput = useMoneyInputProps();
  const selectState = useSelectState();
  const billing = useGetBillingSettings();
  const profile = useGetCompanyProfile();
  const packages = useListQuotePackages({ pageSize: 100 });
  const [replacedBy, setReplacedBy] = useState<{ name: string; hidden: number }>();
  const { close, panel } = useFormPanel(onClose);
  const serviceLine = (
    name: string,
    unit: string | undefined,
    unitPrice: number,
    quantity: number,
  ) => ({
    description: unit ? t("quote.servicePerUnit", { name, unit }) : name,
    unitPrice,
    quantity,
  });
  const create = useCreateQuote({
    mutation: {
      onSuccess: (quote) => {
        notifications.show({ color: "green", message: t("quote.sent", { number: quote.number }) });
        void refreshQuotes(queryClient);
        // The quote page replaces this page, so the panel goes with it
        close();
        void navigate(`/quotes/${quote.id}`);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const lastDay = dayjs(today).add(MAX_VALID_DAYS, "day").format("YYYY-MM-DD");
  const form = useForm({
    initialValues: {
      title: lead.name,
      lines: [newLine({ description: lead.name })],
      validUntil: null as string | null,
      note: "",
    },
    validate: {
      title: (value) => (value.trim() === "" ? t("quote.titleRequired") : null),
      validUntil: (value) =>
        value === null || value < today || value > lastDay ? t("quote.validUntilRequired") : null,
      lines: {
        description: (value) => (value.trim() === "" ? t("quote.descriptionRequired") : null),
        quantity: (value) =>
          typeof value === "number" && value > 0 ? null : t("quote.quantityRequired"),
        unitPrice: (value) =>
          typeof value === "number" && value >= 0 ? null : t("quote.priceRequired"),
      },
    },
  });
  // The default validity comes from the settings, once they are loaded and unless the user chose a day
  const validDays = billing.data?.quoteValidDays;
  useEffect(() => {
    if (validDays !== undefined && !form.isTouched("validUntil")) {
      form.setFieldValue("validUntil", dayjs(today).add(validDays, "day").format("YYYY-MM-DD"));
    }
    // form is a new object on every render; only the loaded settings matter here
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [validDays]);

  // The GST preview waits for the profile, so a business without GST never sees one
  const gstRegistered = profile.data?.gstRegistered ?? false;
  const amounts = quoteAmounts(
    form.values.lines.map((line) => ({
      quantity: typeof line.quantity === "number" ? line.quantity : 0,
      unitPrice: typeof line.unitPrice === "number" ? line.unitPrice : 0,
    })),
    gstRegistered,
  );

  const startFrom = (packageId: string | null) => {
    const chosen = packages.data?.items.find((item) => item.id === packageId);
    if (!chosen) {
      return;
    }
    // Hidden services cannot be quoted anew; when nothing is left, one empty line stays
    const shown = chosen.lines.filter((line) => line.serviceActive);
    form.setFieldValue(
      "lines",
      shown.length === 0
        ? [newLine()]
        : shown.map((line) =>
            newLine({
              serviceId: line.serviceId,
              ...serviceLine(line.serviceName, line.unit, line.unitPrice, line.quantity),
            }),
          ),
    );
    setReplacedBy({ name: chosen.name, hidden: chosen.lines.length - shown.length });
  };

  const addService = (service: ServiceItemResponse) => {
    // An empty first line is replaced instead of kept
    const kept = form.values.lines.filter(
      (line) => line.serviceId !== null || line.description.trim() !== "" || line.unitPrice !== "",
    );
    form.setFieldValue("lines", [
      ...kept,
      newLine({
        serviceId: service.id,
        ...serviceLine(service.name, service.unit, service.unitPrice, 1),
      }),
    ]);
  };

  return (
    <FormPanel panel={panel} title={t("quote.create")} size="xl">
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          if (values.validUntil === null) {
            return;
          }
          create.mutate({
            data: {
              leadId: lead.id,
              title: values.title.trim(),
              validUntil: values.validUntil,
              note: values.note.trim() || undefined,
              lines: values.lines.map((line) => ({
                serviceId: line.serviceId ?? undefined,
                description: line.description.trim(),
                quantity: Number(line.quantity),
                unitPrice: Number(line.unitPrice),
              })),
            },
          });
        })}
      >
        <Stack gap="sm">
          <SimpleGrid cols={{ base: 1, sm: 2 }}>
            <TextInput
              label={t("quote.quoteTitle")}
              required
              maxLength={300}
              {...form.getInputProps("title")}
            />
            <Select
              label={t("quote.startFrom")}
              placeholder={t("quote.startFromPlaceholder")}
              data={(packages.data?.items ?? []).map((item) => ({
                value: item.id,
                label: item.name,
              }))}
              value={null}
              onChange={startFrom}
              {...selectState(packages)}
            />
          </SimpleGrid>
          {replacedBy && (
            <Text size="xs" c="dimmed">
              {t("quote.replaceLines", { name: replacedBy.name })}
              {replacedBy.hidden > 0 &&
                ` ${t("quote.hiddenServices", { count: replacedBy.hidden })}`}
            </Text>
          )}
          <Table.ScrollContainer minWidth={560} type="native">
            <Table verticalSpacing={4} withRowBorders={false}>
              <Table.Thead>
                <Table.Tr>
                  <Table.Th>{t("quote.description")}</Table.Th>
                  <Table.Th w={100}>{t("quote.quantity")}</Table.Th>
                  <Table.Th w={140}>{t("quote.price")}</Table.Th>
                  <Table.Th w={110} ta="right">
                    {t("quote.sum")}
                  </Table.Th>
                  <Table.Th w={36} />
                </Table.Tr>
              </Table.Thead>
              <Table.Tbody>
                {form.values.lines.map((line, index) => (
                  <Table.Tr key={line.key}>
                    <Table.Td>
                      <TextInput
                        aria-label={t("quote.description")}
                        maxLength={500}
                        {...form.getInputProps(`lines.${index}.description`)}
                      />
                    </Table.Td>
                    <Table.Td>
                      <NumberInput
                        aria-label={t("quote.quantity")}
                        min={0}
                        decimalScale={3}
                        hideControls
                        {...form.getInputProps(`lines.${index}.quantity`)}
                      />
                    </Table.Td>
                    <Table.Td>
                      <NumberInput
                        aria-label={t("quote.price")}
                        min={0}
                        decimalScale={2}
                        hideControls
                        {...moneyInput}
                        {...form.getInputProps(`lines.${index}.unitPrice`)}
                      />
                    </Table.Td>
                    <Table.Td ta="right">
                      <Text size="sm">{formatMoney(amounts.lineTotals[index] ?? 0)}</Text>
                    </Table.Td>
                    <Table.Td>
                      <ActionIcon
                        variant="subtle"
                        color="gray"
                        aria-label={t("quote.removeLine")}
                        disabled={form.values.lines.length === 1}
                        onClick={() => {
                          form.removeListItem("lines", index);
                        }}
                      >
                        <Trash2 size={16} />
                      </ActionIcon>
                    </Table.Td>
                  </Table.Tr>
                ))}
              </Table.Tbody>
            </Table>
          </Table.ScrollContainer>
          <Group justify="space-between" align="flex-start">
            <Group gap="xs" align="flex-start">
              <Button
                size="xs"
                variant="light"
                leftSection={<Plus size={14} />}
                disabled={form.values.lines.length >= MAX_LINES}
                onClick={() => {
                  form.insertListItem("lines", newLine());
                }}
              >
                {t("quote.addLine")}
              </Button>
              <ServicePicker disabled={form.values.lines.length >= MAX_LINES} onPick={addService} />
            </Group>
            {profile.isPending ? (
              <Loader size="xs" aria-label={t("common.loading")} />
            ) : profile.isError ? (
              <Text size="sm" c="red">
                {t(apiErrorKey(profile.error))}
              </Text>
            ) : (
              <Totals amounts={amounts} gstRegistered={gstRegistered} />
            )}
          </Group>
          <SimpleGrid cols={{ base: 1, sm: 2 }}>
            <DateField
              label={t("quote.validUntil")}
              required
              minDate={today}
              maxDate={lastDay}
              {...form.getInputProps("validUntil")}
            />
          </SimpleGrid>
          <Textarea
            label={t("quote.note")}
            autosize
            minRows={2}
            maxLength={5000}
            {...form.getInputProps("note")}
          />
          <Alert color="blue" icon={<Info size={16} />}>
            <Text size="sm">{t("quote.sentHint")}</Text>
          </Alert>
          <Group justify="flex-end">
            <Button variant="default" onClick={close}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" loading={create.isPending}>
              {t("quote.send")}
            </Button>
          </Group>
        </Stack>
      </form>
    </FormPanel>
  );
}

function Totals({
  amounts,
  gstRegistered,
}: {
  amounts: { subtotal: number; gst: number; total: number };
  gstRegistered: boolean;
}) {
  const { t } = useTranslation();
  const formatMoney = useFormatMoney();
  const formatPercent = useFormatPercent();
  if (!gstRegistered) {
    return (
      <Text fw={700}>
        {t("quote.totalNoGst")} {formatMoney(amounts.subtotal)}
      </Text>
    );
  }
  return (
    <Stack gap={0} align="flex-end">
      <Text fw={700}>
        {t("quote.subtotal")} {formatMoney(amounts.subtotal)}
      </Text>
      <Text size="sm" c="dimmed">
        {t("quote.gst", { rate: formatPercent(GST_RATE) })} {formatMoney(amounts.gst)}
      </Text>
      <Text size="sm" c="dimmed">
        {t("quote.totalInclGst")} {formatMoney(amounts.total)}
      </Text>
    </Stack>
  );
}

/** Adds a shown service of the price list as a new line; the server searches by name. */
function ServicePicker({
  disabled,
  onPick,
}: {
  disabled: boolean;
  onPick: (service: ServiceItemResponse) => void;
}) {
  const { t } = useTranslation();
  const formatMoney = useFormatMoney();
  const [search, setSearch] = useState("");
  const [debounced] = useDebouncedValue(search.trim(), 250);
  const services = useListServices({
    active: true,
    pageSize: SERVICE_OPTIONS,
    ...(debounced === "" ? {} : { search: debounced }),
  });
  const items = services.data?.items ?? [];
  return (
    <Select
      size="xs"
      w={280}
      searchable
      disabled={disabled}
      aria-label={t("quote.fromPriceList")}
      placeholder={t("quote.fromPriceList")}
      data={items.map((service) => ({
        value: service.id,
        label: t("price.serviceLabel", {
          name: service.name,
          price: formatMoney(service.unitPrice),
        }),
      }))}
      value={null}
      searchValue={search}
      onSearchChange={setSearch}
      filter={({ options }) => options}
      nothingFoundMessage={t(services.isError ? "price.servicesNotLoaded" : "price.nothingFound")}
      rightSection={services.isFetching ? <Loader size="xs" /> : undefined}
      onChange={(id) => {
        const service = items.find((item) => item.id === id);
        if (service) {
          onPick(service);
          setSearch("");
        }
      }}
    />
  );
}
