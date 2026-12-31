import { DateInput, type DateInputProps } from "@mantine/dates";
import dayjs from "dayjs";
import customParseFormat from "dayjs/plugin/customParseFormat";

dayjs.extend(customParseFormat);

/** Typed days are read as dd/MM/yyyy (en-NZ); a value is a yyyy-MM-dd string without a time zone. */
const FORMAT = "DD/MM/YYYY";

const parseDay: DateInputProps["dateParser"] = (input) => {
  const parsed = dayjs(input.trim(), ["D/M/YYYY", FORMAT], true);
  return parsed.isValid() ? parsed.format("YYYY-MM-DD") : null;
};

/** A day field in the NZ format, cleared with the x button. */
export function DateField(props: Omit<DateInputProps, "valueFormat" | "dateParser">) {
  return <DateInput clearable valueFormat={FORMAT} dateParser={parseDay} {...props} />;
}
