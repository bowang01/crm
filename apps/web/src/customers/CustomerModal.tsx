import {
  Alert,
  Button,
  Group,
  Modal,
  Select,
  SimpleGrid,
  Stack,
  Text,
  TextInput,
  Textarea,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import {
  useCreateCustomer,
  useUpdateCustomer,
} from "../api/generated/endpoints/customer-controller/customer-controller";
import { useListEnquiryTypes } from "../api/generated/endpoints/enquiry-type-controller/enquiry-type-controller";
import { useListLeadSources } from "../api/generated/endpoints/lead-source-controller/lead-source-controller";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import type { CustomerResponse } from "../api/generated/model";
import { ApiError, apiErrorKey } from "../api/http";
import { refreshCustomers } from "./customerCache";
import { MemberSelect } from "./MemberSelect";
import { useSelectState } from "./selectState";

/** An owner choice that is not a member: the customer stays Enquiry only. */
const NOBODY = "NOBODY";
const EMAIL = /^\S+@\S+\.\S+$/;
const PHONE = /^[0-9 +()-]*$/;

interface Values {
  name: string;
  companyName: string;
  jobTitle: string;
  phone: string;
  email: string;
  addressLine1: string;
  addressLine2: string;
  suburb: string;
  city: string;
  postcode: string;
  enquiryTypeId: string | null;
  remark: string;
  sourceId: string | null;
  sourceDetail: string;
  ownerId: string;
}

/** Adds a customer, or edits the details of one. Source and owner are chosen only when adding. */
export function CustomerModal(props: {
  customer?: CustomerResponse;
  onClose: () => void;
  onCreated?: (created: CustomerResponse) => void;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const { customer } = props;
  const me = useGetSession().data?.user;
  const sources = useListLeadSources(
    { active: true, pageSize: 100 },
    { query: { enabled: !customer } },
  );
  const enquiryTypes = useListEnquiryTypes({ active: true, pageSize: 100 });
  const form = useForm<Values>({
    initialValues: {
      name: customer?.name ?? "",
      companyName: customer?.companyName ?? "",
      jobTitle: customer?.jobTitle ?? "",
      phone: customer?.phone ?? "",
      email: customer?.email ?? "",
      addressLine1: customer?.addressLine1 ?? "",
      addressLine2: customer?.addressLine2 ?? "",
      suburb: customer?.suburb ?? "",
      city: customer?.city ?? "",
      postcode: customer?.postcode ?? "",
      enquiryTypeId: customer?.enquiryType?.id ?? null,
      remark: customer?.remark ?? "",
      sourceId: null,
      sourceDetail: "",
      ownerId: me?.id ?? NOBODY,
    },
    validate: {
      name: (value) => (value.trim() === "" ? t("customer.nameRequired") : null),
      email: (value) =>
        value.trim() !== "" && !EMAIL.test(value.trim()) ? t("customer.emailInvalid") : null,
      phone: (value) => (PHONE.test(value) ? null : t("customer.phoneInvalid")),
    },
  });
  const chosenSource = sources.data?.items.find((source) => source.id === form.values.sourceId);

  const failed = (error: unknown) => {
    if (error instanceof ApiError && error.code === "DUPLICATE_EMAIL") {
      form.setFieldError("email", t("errors.DUPLICATE_EMAIL"));
    } else {
      notifications.show({ color: "red", message: t(apiErrorKey(error)) });
    }
  };
  const create = useCreateCustomer({
    mutation: {
      onSuccess: (created) => {
        notifications.show({ color: "green", message: t("customer.added") });
        void refreshCustomers(queryClient);
        props.onClose();
        props.onCreated?.(created);
      },
      onError: failed,
    },
  });
  const update = useUpdateCustomer({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("customer.saved") });
        void refreshCustomers(queryClient);
        props.onClose();
      },
      onError: failed,
    },
  });

  // A hidden enquiry type stays on a customer that has it
  const typeOptions = (enquiryTypes.data?.items ?? []).map((type) => ({
    value: type.id,
    label: type.name,
  }));
  if (
    customer?.enquiryType &&
    !typeOptions.some((type) => type.value === customer.enquiryType?.id)
  ) {
    typeOptions.push({ value: customer.enquiryType.id, label: customer.enquiryType.name });
  }
  const selectState = useSelectState();

  return (
    <Modal
      opened
      size="lg"
      onClose={props.onClose}
      title={t(customer ? "customer.edit" : "customer.new")}
    >
      <form
        noValidate
        onSubmit={form.onSubmit((values) => {
          const details = {
            name: values.name.trim(),
            companyName: values.companyName.trim(),
            jobTitle: values.jobTitle.trim(),
            phone: values.phone.trim(),
            email: values.email.trim(),
            addressLine1: values.addressLine1.trim(),
            addressLine2: values.addressLine2.trim(),
            suburb: values.suburb.trim(),
            city: values.city.trim(),
            postcode: values.postcode.trim(),
            remark: values.remark.trim(),
            ...(values.enquiryTypeId === null ? {} : { enquiryTypeId: values.enquiryTypeId }),
          };
          if (customer) {
            update.mutate({ id: customer.id, data: { ...details, version: customer.version } });
          } else {
            create.mutate({
              data: {
                ...details,
                ...(values.sourceId === null ? {} : { sourceId: values.sourceId }),
                sourceDetail: values.sourceDetail.trim(),
                ...(values.ownerId === NOBODY ? {} : { ownerId: values.ownerId }),
              },
            });
          }
        })}
      >
        <Stack>
          <SimpleGrid cols={{ base: 1, sm: 2 }}>
            <TextInput
              label={t("common.name")}
              required
              maxLength={200}
              data-autofocus
              {...form.getInputProps("name")}
            />
            <TextInput
              label={t("customer.companyOptional")}
              maxLength={200}
              {...form.getInputProps("companyName")}
            />
            <TextInput
              label={t("customer.jobTitle")}
              maxLength={100}
              {...form.getInputProps("jobTitle")}
            />
            <TextInput
              label={t("customer.phone")}
              type="tel"
              maxLength={30}
              {...form.getInputProps("phone")}
            />
            <TextInput
              label={t("customer.email")}
              type="email"
              maxLength={256}
              {...form.getInputProps("email")}
            />
            <Select
              label={t("customer.enquiryType")}
              clearable
              data={typeOptions}
              {...selectState(enquiryTypes)}
              {...form.getInputProps("enquiryTypeId")}
            />
          </SimpleGrid>
          <TextInput
            label={t("customer.addressLine1")}
            maxLength={200}
            {...form.getInputProps("addressLine1")}
          />
          <TextInput
            label={t("customer.addressLine2")}
            maxLength={200}
            {...form.getInputProps("addressLine2")}
          />
          <SimpleGrid cols={{ base: 1, sm: 3 }}>
            <TextInput
              label={t("customer.suburb")}
              maxLength={100}
              {...form.getInputProps("suburb")}
            />
            <TextInput label={t("customer.city")} maxLength={100} {...form.getInputProps("city")} />
            <TextInput
              label={t("customer.postcode")}
              maxLength={10}
              {...form.getInputProps("postcode")}
            />
          </SimpleGrid>
          {!customer && (
            <>
              <SimpleGrid cols={{ base: 1, sm: 2 }}>
                <Select
                  label={t("customer.source")}
                  clearable
                  description={t("customer.sourceFixed")}
                  inputWrapperOrder={["label", "input", "description", "error"]}
                  data={(sources.data?.items ?? []).map((source) => ({
                    value: source.id,
                    label: source.name,
                  }))}
                  {...selectState(sources)}
                  {...form.getInputProps("sourceId")}
                />
                <TextInput
                  label={t("customer.sourceDetail")}
                  description={t("customer.sourceDetailHint")}
                  inputWrapperOrder={["label", "input", "description", "error"]}
                  maxLength={300}
                  {...form.getInputProps("sourceDetail")}
                />
              </SimpleGrid>
              {chosenSource?.thirdParty && (
                <Alert color="yellow" p="xs">
                  <Text size="sm">{t("privacy.sourceHint")}</Text>
                </Alert>
              )}
              <MemberSelect
                reach="CREATE"
                label={t("customer.owner")}
                description={t("customer.ownerHint")}
                value={form.values.ownerId}
                onChange={(value) => {
                  form.setFieldValue("ownerId", value ?? NOBODY);
                }}
                meLabel={(name) => t("customer.me", { name })}
                extraOptions={[{ value: NOBODY, label: t("customer.nobody") }]}
              />
            </>
          )}
          <Textarea
            label={t("customer.remark")}
            autosize
            minRows={2}
            maxLength={4000}
            {...form.getInputProps("remark")}
          />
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
