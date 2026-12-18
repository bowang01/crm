import { Button, Group, Modal } from "@mantine/core";
import {
  DateInput,
  type DateInputProps,
  DateTimePicker,
  type DateTimePickerProps,
} from "@mantine/dates";
import type { FormEventHandler, ReactNode } from "react";
import { useTranslation } from "react-i18next";
import { DATE_FORMAT, DATE_TIME_FORMAT } from "./format";

/** Inputs give an empty text or null when nothing is filled in; the store expects undefined. */
export const opt = <T extends string>(value?: T | null) => (value?.trim() as T) || undefined;

/** The prototype checks only that required fields are filled in. */
export function useRules() {
  const { t } = useTranslation();
  return {
    required: (value: unknown) =>
      value === undefined || value === null || String(value).trim() === ""
        ? t("common.required")
        : null,
  };
}

/** A dialog around one form, with Save and Cancel. */
export function FormModal(props: {
  title: string;
  okText?: string;
  danger?: boolean;
  size?: string;
  onSubmit: FormEventHandler<HTMLFormElement>;
  onClose: () => void;
  children: ReactNode;
}) {
  const { t } = useTranslation();
  return (
    <Modal
      opened
      onClose={props.onClose}
      title={props.title}
      size={props.size}
      closeButtonProps={{ "aria-label": t("common.close") }}
    >
      <form
        noValidate
        onSubmit={(e) => {
          // React passes events through portals: a dialog opened from a form must not submit it.
          e.stopPropagation();
          props.onSubmit(e);
        }}
      >
        <div className="fields">{props.children}</div>
        <Group justify="flex-end" mt="lg" gap="xs">
          <Button variant="default" onClick={props.onClose}>
            {t("common.cancel")}
          </Button>
          <Button type="submit" color={props.danger ? "red" : undefined}>
            {props.okText ?? t("common.save")}
          </Button>
        </Group>
      </form>
    </Modal>
  );
}

/** The value is a plain date, YYYY-MM-DD. */
export const DateField = (props: DateInputProps) => (
  <DateInput valueFormat={DATE_FORMAT} placeholder={DATE_FORMAT} clearable {...props} />
);

/** The value is the wall clock of the tenant, YYYY-MM-DD HH:mm:ss; useTime().fromPicker converts it. */
export const DateTimeField = (props: DateTimePickerProps) => (
  <DateTimePicker
    valueFormat={DATE_TIME_FORMAT}
    timePickerProps={{ format: "12h", withDropdown: true, minutesStep: 5 }}
    {...props}
  />
);
