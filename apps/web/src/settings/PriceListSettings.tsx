import {
  ActionIcon,
  Alert,
  Button,
  Group,
  Loader,
  Menu,
  Modal,
  NumberInput,
  Stack,
  Table,
  Text,
  TextInput,
  Title,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { Ellipsis, Plus } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  getListQuotePackagesQueryKey,
  useDeleteQuotePackage,
  useListQuotePackages,
} from "../api/generated/endpoints/quote-package-controller/quote-package-controller";
import {
  getListServicesQueryKey,
  useCreateService,
  useDeleteService,
  useListServices,
  useUpdateService,
} from "../api/generated/endpoints/service-item-controller/service-item-controller";
import type { QuotePackageResponse, ServiceItemResponse } from "../api/generated/model";
import { ApiError, apiErrorKey } from "../api/http";
import { useFormatMoney, useFormatQuantity, useMoneyInputProps } from "../shared/format";
import { QuotePackageModal } from "./QuotePackageModal";
import { ActiveBadge, RowMenu, SETTINGS_PAGE_SIZE, SettingsPagination } from "./SettingsRows";
import { previousPageIfEmpty } from "./paging";

/** The services the business sells, without GST, and the standard quotes made from them. */
export function PriceListSettings() {
  return (
    <Stack gap="xl">
      <ServiceList />
      <QuotePackageList />
    </Stack>
  );
}

function ServiceList() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatMoney = useFormatMoney();
  const [page, setPage] = useState(1);
  const [dialog, setDialog] = useState<{ service?: ServiceItemResponse }>();
  const services = useListServices({ page, pageSize: SETTINGS_PAGE_SIZE });
  const shownPage = previousPageIfEmpty(page, services.data?.items);
  if (shownPage !== page) setPage(shownPage);
  // Standard quotes show the names and prices of their services
  const refresh = () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: getListServicesQueryKey() }),
      queryClient.invalidateQueries({ queryKey: getListQuotePackagesQueryKey() }),
    ]);
  const showError = (error: unknown) =>
    notifications.show({ color: "red", message: t(apiErrorKey(error)) });
  const update = useUpdateService({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("price.saved") });
        void refresh();
      },
      onError: showError,
    },
  });
  const remove = useDeleteService({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("price.deleted") });
        void refresh();
      },
      onError: showError,
    },
  });

  return (
    <Stack gap="md">
      <Group justify="space-between">
        <Title order={3}>{t("price.title")}</Title>
        <Button
          size="xs"
          leftSection={<Plus size={14} />}
          onClick={() => {
            setDialog({});
          }}
        >
          {t("price.add")}
        </Button>
      </Group>
      <Text size="sm" c="dimmed">
        {t("price.hint")}
      </Text>
      {services.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : services.isError ? (
        <LoadError error={services.error} onRetry={() => void services.refetch()} />
      ) : services.data.items.length === 0 ? (
        <Text c="dimmed">{t("common.empty")}</Text>
      ) : (
        <Table.ScrollContainer minWidth={400} type="native">
          <Table verticalSpacing="sm">
            <Table.Thead>
              <Table.Tr>
                <Table.Th>{t("common.name")}</Table.Th>
                <Table.Th>{t("price.unit")}</Table.Th>
                <Table.Th ta="right">{t("price.price")}</Table.Th>
                <Table.Th>{t("price.usedBy")}</Table.Th>
                <Table.Th>{t("common.status")}</Table.Th>
                <Table.Th w={48} />
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {services.data.items.map((service) => (
                <Table.Tr key={service.id} opacity={service.active ? undefined : 0.6}>
                  <Table.Td fw={600}>{service.name}</Table.Td>
                  <Table.Td>
                    {service.unit ?? (
                      <Text size="sm" c="dimmed">
                        {t("common.notSet")}
                      </Text>
                    )}
                  </Table.Td>
                  <Table.Td ta="right">{formatMoney(service.unitPrice)}</Table.Td>
                  <Table.Td>
                    <Text size="sm">{t("price.lineCount", { count: service.lineCount ?? 0 })}</Text>
                  </Table.Td>
                  <Table.Td>
                    <ActiveBadge active={service.active} />
                  </Table.Td>
                  <Table.Td>
                    <RowMenu
                      name={service.name}
                      active={service.active}
                      inUse={service.inUse}
                      onEdit={() => {
                        setDialog({ service });
                      }}
                      onToggle={() => {
                        update.mutate({
                          id: service.id,
                          data: {
                            name: service.name,
                            unit: service.unit ?? "",
                            unitPrice: service.unitPrice,
                            active: !service.active,
                            version: service.version,
                          },
                        });
                      }}
                      onDelete={() => {
                        remove.mutate({ id: service.id });
                      }}
                    />
                  </Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      )}
      {services.data && (
        <SettingsPagination page={page} total={services.data.total} onChange={setPage} />
      )}
      {services.data?.items.some((service) => service.inUse) && (
        <Text size="sm" c="dimmed">
          {t("price.inUse")}
        </Text>
      )}
      {dialog && (
        <ServiceModal
          service={dialog.service}
          onClose={() => {
            setDialog(undefined);
          }}
          onSaved={() => void refresh()}
        />
      )}
    </Stack>
  );
}

function ServiceModal(props: {
  service: ServiceItemResponse | undefined;
  onClose: () => void;
  onSaved: () => void;
}) {
  const { t } = useTranslation();
  const { service } = props;
  const moneyInput = useMoneyInputProps();
  const form = useForm({
    initialValues: {
      name: service?.name ?? "",
      unit: service?.unit ?? "",
      unitPrice: (service?.unitPrice ?? "") as number | string,
    },
    validate: {
      name: (value) => (value.trim() === "" ? t("common.nameRequired") : null),
      unitPrice: (value) =>
        typeof value === "number" && value >= 0 ? null : t("price.priceRequired"),
    },
  });
  const done = () => {
    notifications.show({ color: "green", message: t("price.saved") });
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
  const create = useCreateService({ mutation: { onSuccess: done, onError: failed } });
  const update = useUpdateService({ mutation: { onSuccess: done, onError: failed } });

  return (
    <Modal opened onClose={props.onClose} title={t(service ? "price.edit" : "price.add")}>
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          const data = {
            name: values.name.trim(),
            unit: values.unit.trim(),
            unitPrice: Number(values.unitPrice),
          };
          if (service) {
            update.mutate({
              id: service.id,
              data: { ...data, active: service.active, version: service.version },
            });
          } else {
            create.mutate({ data });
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
          <Group grow align="flex-start">
            <TextInput
              label={t("price.unit")}
              placeholder={t("price.unitHint")}
              maxLength={20}
              {...form.getInputProps("unit")}
            />
            <NumberInput
              label={t("price.price")}
              required
              {...moneyInput}
              min={0}
              allowNegative={false}
              decimalScale={2}
              hideControls
              {...form.getInputProps("unitPrice")}
            />
          </Group>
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

function QuotePackageList() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatMoney = useFormatMoney();
  const formatQuantity = useFormatQuantity();
  const [page, setPage] = useState(1);
  const [dialog, setDialog] = useState<{ quotePackage?: QuotePackageResponse }>();
  const packages = useListQuotePackages({ page, pageSize: SETTINGS_PAGE_SIZE });
  const shownPage = previousPageIfEmpty(page, packages.data?.items);
  if (shownPage !== page) setPage(shownPage);
  // A standard quote makes its services "in use"
  const refresh = () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: getListQuotePackagesQueryKey() }),
      queryClient.invalidateQueries({ queryKey: getListServicesQueryKey() }),
    ]);
  const remove = useDeleteQuotePackage({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("price.packageDeleted") });
        void refresh();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });

  return (
    <Stack gap="md">
      <Group justify="space-between">
        <Title order={3}>{t("price.packages")}</Title>
        <Button
          size="xs"
          leftSection={<Plus size={14} />}
          onClick={() => {
            setDialog({});
          }}
        >
          {t("price.addPackage")}
        </Button>
      </Group>
      <Text size="sm" c="dimmed">
        {t("price.packagesHint")}
      </Text>
      {packages.isPending ? (
        <Loader size="sm" aria-label={t("common.loading")} />
      ) : packages.isError ? (
        <LoadError error={packages.error} onRetry={() => void packages.refetch()} />
      ) : packages.data.items.length === 0 ? (
        <Text c="dimmed">{t("price.noPackages")}</Text>
      ) : (
        <Table.ScrollContainer minWidth={400} type="native">
          <Table verticalSpacing="sm">
            <Table.Thead>
              <Table.Tr>
                <Table.Th>{t("common.name")}</Table.Th>
                <Table.Th>{t("price.lines")}</Table.Th>
                <Table.Th ta="right">{t("price.total")}</Table.Th>
                <Table.Th w={48} />
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {packages.data.items.map((quotePackage) => (
                <Table.Tr key={quotePackage.id}>
                  <Table.Td fw={600}>{quotePackage.name}</Table.Td>
                  <Table.Td>
                    <Stack gap={0}>
                      {quotePackage.lines.map((line, index) => (
                        <Text key={index} size="sm">
                          {t("price.lineSummary", {
                            quantity: formatQuantity(line.quantity),
                            name: line.serviceName,
                          })}
                        </Text>
                      ))}
                    </Stack>
                  </Table.Td>
                  <Table.Td ta="right">{formatMoney(quotePackage.totalExclGst)}</Table.Td>
                  <Table.Td>
                    <Menu position="bottom-end">
                      <Menu.Target>
                        <ActionIcon
                          variant="subtle"
                          color="gray"
                          aria-label={t("common.actions", { name: quotePackage.name })}
                        >
                          <Ellipsis size={18} />
                        </ActionIcon>
                      </Menu.Target>
                      <Menu.Dropdown>
                        <Menu.Item
                          onClick={() => {
                            setDialog({ quotePackage });
                          }}
                        >
                          {t("common.edit")}
                        </Menu.Item>
                        <Menu.Item
                          color="red"
                          onClick={() => {
                            modals.openConfirmModal({
                              title: t("common.deleteTitle", { name: quotePackage.name }),
                              children: <Text size="sm">{t("common.deleteText")}</Text>,
                              labels: { confirm: t("common.delete"), cancel: t("common.cancel") },
                              confirmProps: { color: "red" },
                              onConfirm: () => {
                                remove.mutate({ id: quotePackage.id });
                              },
                            });
                          }}
                        >
                          {t("common.delete")}
                        </Menu.Item>
                      </Menu.Dropdown>
                    </Menu>
                  </Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      )}
      {packages.data && (
        <SettingsPagination page={page} total={packages.data.total} onChange={setPage} />
      )}
      {dialog && (
        <QuotePackageModal
          quotePackage={dialog.quotePackage}
          onClose={() => {
            setDialog(undefined);
          }}
          onSaved={() => void refresh()}
        />
      )}
    </Stack>
  );
}

function LoadError(props: { error: unknown; onRetry: () => void }) {
  const { t } = useTranslation();
  return (
    <Alert color="red">
      <Group justify="space-between">
        {t(apiErrorKey(props.error))}
        <Button size="xs" variant="default" onClick={props.onRetry}>
          {t("common.retry")}
        </Button>
      </Group>
    </Alert>
  );
}
