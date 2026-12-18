import {
  ActionIcon,
  Badge,
  Button,
  Group,
  Menu,
  NumberInput,
  Select,
  Switch,
  Table,
  Text,
  Textarea,
  TextInput,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { Ellipsis, Plus, Trash2 } from "lucide-react";
import { type ReactNode, useState } from "react";
import { useTranslation } from "react-i18next";
import { formatMoney } from "./format";
import { FormModal, opt, useRules } from "./forms";
import type { Billing, EnquiryTypeDef, Profile, QuotePackage, Service } from "./model";
import { useStore } from "./store";
import { toast } from "./toast";
import { Details, Muted, Panel } from "./ui";

// What each business sets up for itself: who it is, what it is asked for, what it sells,
// and how its quotes and invoices look.

/** Edit, hide or show, and delete; a row in use can only be hidden. */
function RowMenu(props: {
  name: string;
  active: boolean;
  used: number;
  onEdit: () => void;
  onToggle: () => void;
  onDelete: () => void;
}) {
  const { t } = useTranslation();
  return (
    <Menu position="bottom-end">
      <Menu.Target>
        <ActionIcon
          variant="subtle"
          color="gray"
          aria-label={t("members.actions", { name: props.name })}
        >
          <Ellipsis size={18} />
        </ActionIcon>
      </Menu.Target>
      <Menu.Dropdown>
        <Menu.Item onClick={props.onEdit}>{t("common.edit")}</Menu.Item>
        <Menu.Item onClick={props.onToggle}>
          {t(props.active ? "sources.hide" : "sources.show")}
        </Menu.Item>
        <Menu.Item
          color="red"
          onClick={() => (props.used > 0 ? toast.warning(t("business.inUse")) : props.onDelete())}
        >
          {t("common.delete")}
        </Menu.Item>
      </Menu.Dropdown>
    </Menu>
  );
}

const Status = ({ active }: { active: boolean }) => {
  const { t } = useTranslation();
  return (
    <Badge color={active ? "teal" : "gray"}>{t(active ? "sources.active" : "sources.hidden")}</Badge>
  );
};

// Company profile

export function ProfileSettings() {
  const { t } = useTranslation();
  const { tenant } = useStore();
  const [editing, setEditing] = useState(false);
  return (
    <Panel
      title={t("business.profile")}
      extra={
        <Button size="xs" variant="default" onClick={() => setEditing(true)}>
          {t("common.edit")}
        </Button>
      }
    >
      <Text size="sm" c="dimmed" mb="md">
        {t("business.profileHint")}
      </Text>
      <Details
        items={[
          [t("business.name"), tenant.name],
          [t("business.legalName"), tenant.legalName],
          [t("business.nzbn"), tenant.nzbn],
          [
            t("business.gst"),
            tenant.gstRegistered
              ? t("business.gstNumberValue", { number: tenant.gstNumber ?? "" })
              : t("business.notRegistered"),
          ],
          [t("business.address"), tenant.address],
          [t("common.phone"), tenant.phone],
          [t("common.email"), tenant.email],
          [t("business.website"), tenant.website],
          [t("business.bank"), tenant.bankAccount],
          [t("settings.timeZone"), tenant.timeZone],
          [t("settings.currency"), "NZD"],
        ]}
      />
      {editing && <ProfileModal onClose={() => setEditing(false)} />}
    </Panel>
  );
}

function ProfileModal({ onClose }: { onClose: () => void }) {
  const { t } = useTranslation();
  const rules = useRules();
  const { tenant, saveProfile } = useStore();
  const form = useForm({
    initialValues: {
      name: tenant.name,
      legalName: tenant.legalName ?? "",
      nzbn: tenant.nzbn ?? "",
      gstRegistered: tenant.gstRegistered,
      gstNumber: tenant.gstNumber ?? "",
      address: tenant.address ?? "",
      phone: tenant.phone ?? "",
      email: tenant.email ?? "",
      website: tenant.website ?? "",
      bankAccount: tenant.bankAccount ?? "",
    },
    validate: {
      name: rules.required,
      gstNumber: (value, v) => (v.gstRegistered ? rules.required(value) : null),
    },
  });
  const field = (key: Exclude<keyof typeof form.values, "gstRegistered">, label: string) => (
    <TextInput label={label} {...form.getInputProps(key)} />
  );
  return (
    <FormModal
      size="lg"
      title={t("business.profile")}
      onClose={onClose}
      onSubmit={form.onSubmit((v) => {
        const profile: Profile = {
          name: v.name.trim(),
          gstRegistered: v.gstRegistered,
          legalName: opt(v.legalName),
          nzbn: opt(v.nzbn),
          gstNumber: v.gstRegistered ? opt(v.gstNumber) : undefined,
          address: opt(v.address),
          phone: opt(v.phone),
          email: opt(v.email),
          website: opt(v.website),
          bankAccount: opt(v.bankAccount),
        };
        saveProfile(profile);
        toast.success(t("business.saved"));
        onClose();
      })}
    >
      <div className="two-columns">
        <TextInput label={t("business.name")} required {...form.getInputProps("name")} />
        {field("legalName", t("business.legalName"))}
        {field("nzbn", t("business.nzbn"))}
        {field("website", t("business.website"))}
        {field("phone", t("common.phone"))}
        {field("email", t("common.email"))}
      </div>
      {field("address", t("business.address"))}
      <Switch
        label={t("business.gstRegistered")}
        description={t("business.gstHint")}
        {...form.getInputProps("gstRegistered", { type: "checkbox" })}
      />
      <div className="two-columns">
        {form.values.gstRegistered && (
          <TextInput label={t("business.gstNumber")} required {...form.getInputProps("gstNumber")} />
        )}
        {field("bankAccount", t("business.bank"))}
      </div>
    </FormModal>
  );
}

// Enquiry types

function NameModal(props: {
  title: string;
  name?: string;
  taken: (name: string) => boolean;
  onSave: (name: string) => void;
  onClose: () => void;
  children?: ReactNode;
}) {
  const { t } = useTranslation();
  const rules = useRules();
  const form = useForm({
    initialValues: { name: props.name ?? "" },
    validate: {
      name: (value) =>
        rules.required(value) ?? (props.taken(value.trim()) ? t("business.taken") : null),
    },
  });
  return (
    <FormModal
      title={props.title}
      onClose={props.onClose}
      onSubmit={form.onSubmit(({ name }) => {
        props.onSave(name.trim());
        toast.success(t("business.saved"));
        props.onClose();
      })}
    >
      <TextInput label={t("common.name")} required maxLength={40} {...form.getInputProps("name")} />
    </FormModal>
  );
}

const sameName = (a: string, b: string) => a.toLowerCase() === b.toLowerCase();

export function EnquiryTypeSettings() {
  const { t } = useTranslation();
  const { enquiryTypes, enquiryTypeUse, saveEnquiryType, deleteEnquiryType } = useStore();
  const [dialog, setDialog] = useState<{ row?: EnquiryTypeDef }>();
  return (
    <Panel
      title={t("enquiryType.title")}
      count={enquiryTypes.length}
      extra={
        <Button size="xs" leftSection={<Plus size={14} />} onClick={() => setDialog({})}>
          {t("enquiryType.add")}
        </Button>
      }
    >
      <Text size="sm" c="dimmed" mb="md">
        {t("enquiryType.hint")}
      </Text>
      <Table verticalSpacing="sm">
        <Table.Thead>
          <Table.Tr>
            <Table.Th>{t("common.name")}</Table.Th>
            <Table.Th>{t("sources.used")}</Table.Th>
            <Table.Th>{t("common.status")}</Table.Th>
            <Table.Th w={48} />
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody>
          {enquiryTypes.map((x) => {
            const used = enquiryTypeUse(x.id);
            return (
              <Table.Tr key={x.id} opacity={x.active ? undefined : 0.6}>
                <Table.Td fw={600}>{x.name}</Table.Td>
                <Table.Td>{t("sources.records", { count: used })}</Table.Td>
                <Table.Td>
                  <Status active={x.active} />
                </Table.Td>
                <Table.Td>
                  <RowMenu
                    name={x.name}
                    active={x.active}
                    used={used}
                    onEdit={() => setDialog({ row: x })}
                    onToggle={() => saveEnquiryType({ ...x, active: !x.active })}
                    onDelete={() => {
                      deleteEnquiryType(x.id);
                      toast.success(t("business.deleted"));
                    }}
                  />
                </Table.Td>
              </Table.Tr>
            );
          })}
        </Table.Tbody>
      </Table>
      {dialog && (
        <NameModal
          title={t(dialog.row ? "enquiryType.edit" : "enquiryType.add")}
          name={dialog.row?.name}
          taken={(name) => enquiryTypes.some((x) => x.id !== dialog.row?.id && sameName(x.name, name))}
          onSave={(name) => saveEnquiryType({ id: "", active: true, ...dialog.row, name })}
          onClose={() => setDialog(undefined)}
        />
      )}
    </Panel>
  );
}

// Price list and standard quotes

function ServiceModal({ service, onClose }: { service?: Service; onClose: () => void }) {
  const { t } = useTranslation();
  const rules = useRules();
  const { services, saveService } = useStore();
  const form = useForm({
    initialValues: {
      name: service?.name ?? "",
      unit: service?.unit ?? "",
      price: (service?.price ?? "") as number | string,
    },
    validate: {
      name: (value) =>
        rules.required(value) ??
        (services.some((x) => x.id !== service?.id && sameName(x.name, value.trim()))
          ? t("business.taken")
          : null),
      price: rules.required,
    },
  });
  return (
    <FormModal
      title={t(service ? "price.edit" : "price.add")}
      onClose={onClose}
      onSubmit={form.onSubmit((v) => {
        saveService({
          id: service?.id ?? "",
          active: service?.active ?? true,
          name: v.name.trim(),
          unit: opt(v.unit),
          price: Number(v.price),
        });
        toast.success(t("business.saved"));
        onClose();
      })}
    >
      <TextInput label={t("common.name")} required maxLength={80} {...form.getInputProps("name")} />
      <div className="two-columns">
        <TextInput
          label={t("price.unit")}
          placeholder={t("price.unitHint")}
          maxLength={20}
          {...form.getInputProps("unit")}
        />
        <NumberInput
          label={t("price.price")}
          required
          prefix="$"
          thousandSeparator=","
          min={0}
          decimalScale={2}
          hideControls
          {...form.getInputProps("price")}
        />
      </div>
    </FormModal>
  );
}

function PackageModal({ row, onClose }: { row?: QuotePackage; onClose: () => void }) {
  const { t } = useTranslation();
  const rules = useRules();
  const { services, packages, savePackage } = useStore();
  const form = useForm({
    initialValues: {
      name: row?.name ?? "",
      lines: (row?.lines ?? [{ serviceId: "", quantity: 1 }]) as {
        serviceId: string;
        quantity: number | string;
      }[],
    },
    validate: {
      name: (value) =>
        rules.required(value) ??
        (packages.some((x) => x.id !== row?.id && sameName(x.name, value.trim()))
          ? t("business.taken")
          : null),
      lines: { serviceId: rules.required, quantity: rules.required },
    },
  });
  return (
    <FormModal
      size="lg"
      title={t(row ? "price.editPackage" : "price.addPackage")}
      onClose={onClose}
      onSubmit={form.onSubmit((v) => {
        savePackage({
          id: row?.id ?? "",
          name: v.name.trim(),
          lines: v.lines.map((x) => ({ serviceId: x.serviceId, quantity: Number(x.quantity) })),
        });
        toast.success(t("business.saved"));
        onClose();
      })}
    >
      <TextInput label={t("common.name")} required maxLength={80} {...form.getInputProps("name")} />
      <div>
        <Text size="sm" fw={500} mb={4}>
          {t("price.lines")}
        </Text>
        {form.values.lines.map((_, i) => (
          <Group key={i} gap="xs" mb="xs" wrap="nowrap" align="flex-start">
            <Select
              flex={1}
              searchable
              aria-label={t("price.service")}
              placeholder={t("price.service")}
              data={services
                .filter((x) => x.active || row?.lines.some((l) => l.serviceId === x.id))
                .map((x) => ({ value: x.id, label: `${x.name}, ${formatMoney(x.price)}` }))}
              {...form.getInputProps(`lines.${i}.serviceId`)}
            />
            <NumberInput
              w={90}
              min={0}
              hideControls
              aria-label={t("quote.quantity")}
              {...form.getInputProps(`lines.${i}.quantity`)}
            />
            <ActionIcon
              variant="subtle"
              color="gray"
              mt={4}
              aria-label={t("common.delete")}
              disabled={form.values.lines.length === 1}
              onClick={() => form.removeListItem("lines", i)}
            >
              <Trash2 size={16} />
            </ActionIcon>
          </Group>
        ))}
        <Button
          size="xs"
          variant="light"
          leftSection={<Plus size={14} />}
          onClick={() => form.insertListItem("lines", { serviceId: "", quantity: 1 })}
        >
          {t("quote.addLine")}
        </Button>
      </div>
    </FormModal>
  );
}

export function PriceListSettings() {
  const { t } = useTranslation();
  const { services, packages, saveService, deleteService, deletePackage } = useStore();
  const [service, setService] = useState<{ row?: Service }>();
  const [pack, setPack] = useState<{ row?: QuotePackage }>();
  const serviceOf = (id: string) => services.find((x) => x.id === id);
  const totalOf = (p: QuotePackage) =>
    p.lines.reduce((sum, l) => sum + (serviceOf(l.serviceId)?.price ?? 0) * l.quantity, 0);

  return (
    <div className="stack">
      <Panel
        title={t("price.title")}
        count={services.length}
        extra={
          <Button size="xs" leftSection={<Plus size={14} />} onClick={() => setService({})}>
            {t("price.add")}
          </Button>
        }
      >
        <Text size="sm" c="dimmed" mb="md">
          {t("price.hint")}
        </Text>
        <Table verticalSpacing="sm">
          <Table.Thead>
            <Table.Tr>
              <Table.Th>{t("common.name")}</Table.Th>
              <Table.Th>{t("price.unit")}</Table.Th>
              <Table.Th ta="right">{t("price.price")}</Table.Th>
              <Table.Th>{t("common.status")}</Table.Th>
              <Table.Th w={48} />
            </Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {services.map((x) => (
              <Table.Tr key={x.id} opacity={x.active ? undefined : 0.6}>
                <Table.Td fw={600}>{x.name}</Table.Td>
                <Table.Td>{x.unit ?? <Muted>{t("common.none")}</Muted>}</Table.Td>
                <Table.Td ta="right" className="number">
                  {formatMoney(x.price)}
                </Table.Td>
                <Table.Td>
                  <Status active={x.active} />
                </Table.Td>
                <Table.Td>
                  <RowMenu
                    name={x.name}
                    active={x.active}
                    used={packages.filter((p) => p.lines.some((l) => l.serviceId === x.id)).length}
                    onEdit={() => setService({ row: x })}
                    onToggle={() => saveService({ ...x, active: !x.active })}
                    onDelete={() => {
                      deleteService(x.id);
                      toast.success(t("business.deleted"));
                    }}
                  />
                </Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      </Panel>
      <Panel
        title={t("price.packages")}
        count={packages.length}
        extra={
          <Button size="xs" leftSection={<Plus size={14} />} onClick={() => setPack({})}>
            {t("price.addPackage")}
          </Button>
        }
      >
        <Text size="sm" c="dimmed" mb="md">
          {t("price.packagesHint")}
        </Text>
        {packages.length === 0 && <Muted>{t("price.noPackages")}</Muted>}
        <ul className="rows">
          {packages.map((p) => (
            <li key={p.id}>
              <div className="row-line">
                <strong>{p.name}</strong>
                <Group gap="xs">
                  <span className="number">{formatMoney(totalOf(p))}</span>
                  <Button size="compact-xs" variant="default" onClick={() => setPack({ row: p })}>
                    {t("common.edit")}
                  </Button>
                  <ActionIcon
                    variant="subtle"
                    color="red"
                    aria-label={t("common.delete")}
                    onClick={() => {
                      deletePackage(p.id);
                      toast.success(t("business.deleted"));
                    }}
                  >
                    <Trash2 size={16} />
                  </ActionIcon>
                </Group>
              </div>
              <div className="row-sub">
                {p.lines.map((l, i) => (
                  <span key={i}>
                    {l.quantity} × {serviceOf(l.serviceId)?.name}
                  </span>
                ))}
              </div>
            </li>
          ))}
        </ul>
      </Panel>
      {service && <ServiceModal service={service.row} onClose={() => setService(undefined)} />}
      {pack && <PackageModal row={pack.row} onClose={() => setPack(undefined)} />}
    </div>
  );
}

// Quotes and invoices

export function BillingSettings() {
  const { t } = useTranslation();
  const rules = useRules();
  const { billing, saveBilling } = useStore();
  const form = useForm({
    initialValues: billing,
    validate: {
      quotePrefix: rules.required,
      nextQuote: rules.required,
      quoteValidDays: rules.required,
      invoicePrefix: rules.required,
      nextInvoice: rules.required,
      paymentDays: rules.required,
    },
  });
  const v = form.values;
  const number = (key: "nextQuote" | "nextInvoice" | "quoteValidDays" | "paymentDays") => (
    <NumberInput
      label={t(`billing.${key}`)}
      required
      min={1}
      allowDecimal={false}
      hideControls
      {...form.getInputProps(key)}
    />
  );
  return (
    <Panel title={t("billing.title")}>
      <form
        noValidate
        onSubmit={form.onSubmit((values: Billing) => {
          saveBilling({
            ...values,
            quoteTerms: values.quoteTerms.trim(),
            invoiceNote: values.invoiceNote.trim(),
          });
          form.resetDirty(values);
          toast.success(t("business.saved"));
        })}
      >
        <div className="stack" style={{ maxWidth: 720 }}>
          <Text fw={600}>{t("quote.title")}</Text>
          <div className="three-columns">
            <TextInput
              label={t("billing.prefix")}
              required
              maxLength={8}
              {...form.getInputProps("quotePrefix")}
            />
            {number("nextQuote")}
            {number("quoteValidDays")}
          </div>
          <Text size="sm" c="dimmed">
            {t("billing.nextNumber", { number: `${v.quotePrefix}${String(v.nextQuote)}` })}
          </Text>
          <Textarea
            label={t("billing.quoteTerms")}
            description={t("billing.quoteTermsHint")}
            autosize
            minRows={3}
            {...form.getInputProps("quoteTerms")}
          />
          <Text fw={600} mt="md">
            {t("invoice.title")}
          </Text>
          <div className="three-columns">
            <TextInput
              label={t("billing.prefix")}
              required
              maxLength={8}
              {...form.getInputProps("invoicePrefix")}
            />
            {number("nextInvoice")}
            {number("paymentDays")}
          </div>
          <Text size="sm" c="dimmed">
            {t("billing.nextNumber", { number: `${v.invoicePrefix}${String(v.nextInvoice)}` })}
          </Text>
          <Textarea
            label={t("billing.invoiceNote")}
            description={t("billing.invoiceNoteHint")}
            autosize
            minRows={2}
            {...form.getInputProps("invoiceNote")}
          />
          <Group>
            <Button type="submit" disabled={!form.isDirty()}>
              {t("common.save")}
            </Button>
          </Group>
        </div>
      </form>
    </Panel>
  );
}
