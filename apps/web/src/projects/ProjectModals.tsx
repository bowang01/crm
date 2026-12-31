import {
  Button,
  Group,
  Modal,
  NumberInput,
  Select,
  SimpleGrid,
  Stack,
  Text,
  TextInput,
  Textarea,
} from "@mantine/core";
import { type UseFormReturnType, useForm } from "@mantine/form";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import { useGetCustomer } from "../api/generated/endpoints/customer-controller/customer-controller";
import { useListEnquiryTypes } from "../api/generated/endpoints/enquiry-type-controller/enquiry-type-controller";
import {
  useCreateProject,
  useUpdateProject,
} from "../api/generated/endpoints/project-controller/project-controller";
import type { ProjectResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { MemberSelect } from "../customers/MemberSelect";
import { useSelectState } from "../customers/selectState";
import { CustomerSelect } from "../leads/CustomerSelect";
import { DateField } from "../shared/DateField";
import { useMoneyInputProps } from "../shared/format";
import { refreshProjects } from "./projectCache";

interface Values {
  name: string;
  enquiryTypeId: string | null;
  description: string;
  siteAddress: string;
  amount: number | string;
  startDate: string | null;
  dueDate: string | null;
}

function validateDates(values: Values, t: (key: "project.dueBeforeStart") => string) {
  return values.startDate && values.dueDate && values.dueDate < values.startDate
    ? { dueDate: t("project.dueBeforeStart") }
    : {};
}

/** The fields the two modals share. */
function ProjectFields({
  form,
  keptEnquiryType,
}: {
  form: Pick<UseFormReturnType<Values>, "getInputProps">;
  /** A hidden enquiry type stays on a project that has it. */
  keptEnquiryType?: { id: string; name: string } | undefined;
}) {
  const { t } = useTranslation();
  const moneyInput = useMoneyInputProps();
  const selectState = useSelectState();
  const enquiryTypes = useListEnquiryTypes({ active: true, pageSize: 100 });
  const typeOptions = (enquiryTypes.data?.items ?? []).map((type) => ({
    value: type.id,
    label: type.name,
  }));
  if (keptEnquiryType && !typeOptions.some((type) => type.value === keptEnquiryType.id)) {
    typeOptions.push({ value: keptEnquiryType.id, label: keptEnquiryType.name });
  }
  return (
    <>
      <TextInput
        label={t("project.name")}
        required
        maxLength={200}
        data-autofocus
        {...form.getInputProps("name")}
      />
      <SimpleGrid cols={{ base: 1, sm: 2 }}>
        <Select
          label={t("project.enquiryType")}
          clearable
          data={typeOptions}
          {...selectState(enquiryTypes)}
          {...form.getInputProps("enquiryTypeId")}
        />
        <TextInput
          label={t("project.siteAddress")}
          maxLength={500}
          {...form.getInputProps("siteAddress")}
        />
        <NumberInput
          label={t("project.amountLabel")}
          min={0}
          decimalScale={2}
          hideControls
          {...moneyInput}
          {...form.getInputProps("amount")}
        />
        <div />
        <DateField label={t("project.startDate")} {...form.getInputProps("startDate")} />
        <DateField label={t("project.dueDate")} {...form.getInputProps("dueDate")} />
      </SimpleGrid>
      <Textarea
        label={t("project.description")}
        autosize
        minRows={3}
        maxLength={4000}
        {...form.getInputProps("description")}
      />
    </>
  );
}

function amountOf(value: number | string): number | undefined {
  return typeof value === "number" ? value : undefined;
}

/**
 * A project on its own. It belongs to the owner of the customer; a customer without an owner (Enquiry
 * only) gets the owner chosen here, who then owns the customer too.
 */
export function NewProjectModal(props: {
  onClose: () => void;
  onCreated: (project: ProjectResponse) => void;
  /** A customer chosen before the modal opened, e.g. from the customer page. */
  customer?: { id: string; name: string };
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const create = useCreateProject({
    mutation: {
      onSuccess: (project) => {
        notifications.show({ color: "green", message: t("project.createdMessage") });
        void refreshProjects(queryClient);
        props.onCreated(project);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const form = useForm<Values & { customerId: string | null; ownerId: string | null }>({
    initialValues: {
      customerId: props.customer?.id ?? null,
      ownerId: null,
      name: "",
      enquiryTypeId: null,
      description: "",
      siteAddress: "",
      amount: "",
      startDate: null,
      dueDate: null,
    },
    validate: {
      customerId: (value) => (value === null ? t("project.customerRequired") : null),
      name: (value) => (value.trim() === "" ? t("project.nameRequired") : null),
      dueDate: (_, values) => validateDates(values, t).dueDate ?? null,
    },
  });
  // Only a customer without an owner needs one chosen
  const customer = useGetCustomer(form.values.customerId ?? "", {
    query: { enabled: form.values.customerId !== null },
  });
  const needsOwner = form.values.customerId !== null && customer.data?.enquiryOnly === true;

  return (
    <Modal opened onClose={props.onClose} title={t("project.new")} size="lg">
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          if (values.customerId === null || (needsOwner && values.ownerId === null)) {
            if (needsOwner && values.ownerId === null) {
              form.setFieldError("ownerId", t("project.ownerRequired"));
            }
            return;
          }
          create.mutate({
            data: {
              customerId: values.customerId,
              name: values.name.trim(),
              enquiryTypeId: values.enquiryTypeId ?? undefined,
              description: values.description.trim() || undefined,
              siteAddress: values.siteAddress.trim() || undefined,
              amount: amountOf(values.amount),
              startDate: values.startDate ?? undefined,
              dueDate: values.dueDate ?? undefined,
              ownerId: needsOwner ? (values.ownerId ?? undefined) : undefined,
            },
          });
        })}
      >
        <Stack gap="sm">
          <CustomerSelect
            label={t("project.customer")}
            placeholder={t("project.customerPlaceholder")}
            value={form.values.customerId}
            onChange={(value) => {
              form.setFieldValue("customerId", value);
              form.setFieldValue("ownerId", null);
            }}
            {...(props.customer
              ? { initial: { value: props.customer.id, label: props.customer.name } }
              : {})}
          />
          {form.errors.customerId && (
            <Text size="xs" c="red">
              {form.errors.customerId}
            </Text>
          )}
          {needsOwner && (
            <MemberSelect
              reach="CREATE"
              label={t("project.owner")}
              description={t("project.ownerWhy")}
              value={form.values.ownerId}
              onChange={(value) => {
                form.setFieldValue("ownerId", value);
              }}
              meLabel={(name) => t("customer.me", { name })}
            />
          )}
          {form.errors.ownerId && (
            <Text size="xs" c="red">
              {form.errors.ownerId}
            </Text>
          )}
          <ProjectFields form={form} />
          <Group justify="flex-end">
            <Button variant="default" onClick={props.onClose}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" loading={create.isPending}>
              {t("common.save")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}

/** The details of a project; its customer and status stay as they are. */
export function EditProjectModal({
  project,
  onClose,
}: {
  project: ProjectResponse;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const update = useUpdateProject({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("project.saved") });
        void refreshProjects(queryClient);
        onClose();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const form = useForm<Values>({
    initialValues: {
      name: project.name,
      enquiryTypeId: project.enquiryType?.id ?? null,
      description: project.description ?? "",
      siteAddress: project.siteAddress ?? "",
      amount: project.amount ?? "",
      startDate: project.startDate ?? null,
      dueDate: project.dueDate ?? null,
    },
    validate: {
      name: (value) => (value.trim() === "" ? t("project.nameRequired") : null),
      dueDate: (_, values) => validateDates(values, t).dueDate ?? null,
    },
  });

  return (
    <Modal opened onClose={onClose} title={t("project.edit")} size="lg">
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          update.mutate({
            id: project.id,
            data: {
              name: values.name.trim(),
              enquiryTypeId: values.enquiryTypeId ?? undefined,
              description: values.description.trim() || undefined,
              siteAddress: values.siteAddress.trim() || undefined,
              amount: amountOf(values.amount),
              startDate: values.startDate ?? undefined,
              dueDate: values.dueDate ?? undefined,
              version: project.version,
            },
          });
        })}
      >
        <Stack gap="sm">
          <ProjectFields form={form} keptEnquiryType={project.enquiryType} />
          <Group justify="flex-end">
            <Button variant="default" onClick={onClose}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" loading={update.isPending}>
              {t("common.save")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}
