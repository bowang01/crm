import {
  ActionIcon,
  Button,
  Group,
  Loader,
  Modal,
  NumberInput,
  Select,
  Stack,
  Text,
  TextInput,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { useDebouncedValue } from "@mantine/hooks";
import { notifications } from "@mantine/notifications";
import { Plus, Trash2 } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  useCreateQuotePackage,
  useUpdateQuotePackage,
} from "../api/generated/endpoints/quote-package-controller/quote-package-controller";
import { useListServices } from "../api/generated/endpoints/service-item-controller/service-item-controller";
import type { QuotePackageResponse } from "../api/generated/model";
import { ApiError, apiErrorKey } from "../api/http";
import { useFormatMoney } from "../shared/format";

/** Services offered per search; typing narrows them down on the server. */
const SERVICE_OPTIONS = 20;

interface LineValues {
  key: string;
  serviceId: string | null;
  /** Shown for the chosen service, also when it is not among the current search results. */
  label: string;
  quantity: number | string;
}

/** Adds or edits a standard quote: a name and services of the price list with quantities. */
export function QuotePackageModal(props: {
  quotePackage: QuotePackageResponse | undefined;
  onClose: () => void;
  onSaved: () => void;
}) {
  const { t } = useTranslation();
  const formatMoney = useFormatMoney();
  const { quotePackage } = props;
  const form = useForm({
    initialValues: {
      name: quotePackage?.name ?? "",
      lines: quotePackage?.lines.map((line): LineValues => ({
        key: crypto.randomUUID(),
        serviceId: line.serviceId,
        label: line.serviceActive
          ? t("price.serviceLabel", {
              name: line.serviceName,
              price: formatMoney(line.unitPrice),
            })
          : t("price.hiddenService", { name: line.serviceName }),
        quantity: line.quantity,
      })) ?? [newLine()],
    },
    validate: {
      name: (value) => (value.trim() === "" ? t("common.nameRequired") : null),
      lines: {
        serviceId: (value) => (value === null ? t("price.serviceRequired") : null),
        quantity: (value) =>
          typeof value === "number" && value > 0 ? null : t("price.quantityRequired"),
      },
    },
  });
  const done = () => {
    notifications.show({ color: "green", message: t("price.packageSaved") });
    props.onSaved();
    props.onClose();
  };
  const failed = (error: unknown) => {
    if (error instanceof ApiError && error.code === "NAME_TAKEN") {
      form.setFieldError("name", t("settings.taken"));
    } else {
      notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    }
  };
  const create = useCreateQuotePackage({ mutation: { onSuccess: done, onError: failed } });
  const update = useUpdateQuotePackage({ mutation: { onSuccess: done, onError: failed } });

  return (
    <Modal
      opened
      size="lg"
      onClose={props.onClose}
      title={t(quotePackage ? "price.editPackage" : "price.addPackage")}
    >
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          const name = values.name.trim();
          const lines = values.lines.map((line) => ({
            serviceId: line.serviceId ?? "",
            quantity: Number(line.quantity),
          }));
          if (quotePackage) {
            update.mutate({
              id: quotePackage.id,
              data: { name, lines, version: quotePackage.version },
            });
          } else {
            create.mutate({ data: { name, lines } });
          }
        })}
      >
        <Stack>
          <TextInput
            label={t("common.name")}
            required
            maxLength={80}
            data-autofocus
            {...form.getInputProps("name")}
          />
          <div>
            <Text size="sm" fw={500} mb={4}>
              {t("price.lines")}
            </Text>
            {form.values.lines.map((line, index) => (
              <Group key={line.key} gap="xs" mb="xs" wrap="nowrap" align="flex-start">
                <ServiceSelect
                  value={line.serviceId}
                  label={line.label}
                  error={form.errors[`lines.${String(index)}.serviceId`]}
                  onChange={(serviceId, label) => {
                    form.setFieldValue(`lines.${String(index)}.serviceId`, serviceId);
                    form.setFieldValue(`lines.${String(index)}.label`, label);
                  }}
                />
                <NumberInput
                  w={100}
                  min={0}
                  allowNegative={false}
                  decimalScale={3}
                  hideControls
                  aria-label={t("price.quantity")}
                  {...form.getInputProps(`lines.${String(index)}.quantity`)}
                />
                <ActionIcon
                  variant="subtle"
                  color="gray"
                  mt={4}
                  aria-label={t("price.removeLine")}
                  disabled={form.values.lines.length === 1}
                  onClick={() => {
                    form.removeListItem("lines", index);
                  }}
                >
                  <Trash2 size={16} />
                </ActionIcon>
              </Group>
            ))}
            <Button
              size="xs"
              variant="light"
              leftSection={<Plus size={14} />}
              disabled={form.values.lines.length >= 50}
              onClick={() => {
                form.insertListItem("lines", newLine());
              }}
            >
              {t("price.addLine")}
            </Button>
          </div>
          <Group justify="flex-end">
            <Button variant="default" onClick={props.onClose}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" loading={create.isPending || update.isPending}>
              {t("common.save")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}

function newLine(): LineValues {
  return { key: crypto.randomUUID(), serviceId: null, label: "", quantity: 1 };
}

/** A shown service of the price list, found by name on the server. */
function ServiceSelect(props: {
  value: string | null;
  label: string;
  error: unknown;
  onChange: (serviceId: string | null, label: string) => void;
}) {
  const { t } = useTranslation();
  const formatMoney = useFormatMoney();
  const [search, setSearch] = useState("");
  const [debounced] = useDebouncedValue(search, 250);
  // The search box shows the chosen service's label; that is no search
  const searchText = debounced === props.label ? "" : debounced.trim();
  const services = useListServices({
    active: true,
    pageSize: SERVICE_OPTIONS,
    ...(searchText === "" ? {} : { search: searchText }),
  });
  const options = (services.data?.items ?? []).map((service) => ({
    value: service.id,
    label: t("price.serviceLabel", { name: service.name, price: formatMoney(service.unitPrice) }),
  }));
  if (props.value !== null && !options.some((option) => option.value === props.value)) {
    options.push({ value: props.value, label: props.label });
  }

  return (
    <Select
      flex={1}
      searchable
      aria-label={t("price.service")}
      placeholder={t("price.service")}
      data={options}
      value={props.value}
      searchValue={search}
      onSearchChange={setSearch}
      // The server already searched
      filter={({ options: found }) => found}
      nothingFoundMessage={t(services.isError ? "price.servicesNotLoaded" : "price.nothingFound")}
      rightSection={services.isFetching ? <Loader size="xs" /> : undefined}
      error={
        typeof props.error === "string"
          ? props.error
          : services.isError
            ? t(apiErrorKey(services.error))
            : undefined
      }
      onChange={(serviceId, option) => {
        props.onChange(serviceId, option?.label ?? "");
      }}
    />
  );
}
