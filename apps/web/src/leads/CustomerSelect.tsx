import { Select } from "@mantine/core";
import { useDebouncedValue } from "@mantine/hooks";
import { useState } from "react";
import { useListCustomers } from "../api/generated/endpoints/customer-controller/customer-controller";
import { useSelectState } from "../customers/selectState";

interface Option {
  value: string;
  label: string;
}

/** Chooses a customer the member can open, searched on the server by name, company, email or phone. */
export function CustomerSelect(props: {
  value: string | null;
  onChange: (value: string | null) => void;
  /** The label of a customer chosen before the page opened, e.g. from the customer page. */
  initial?: Option;
  label: string;
  placeholder: string;
}) {
  const selectState = useSelectState();
  const [search, setSearch] = useState("");
  const [known, setKnown] = useState<Record<string, string>>(
    props.initial ? { [props.initial.value]: props.initial.label } : {},
  );
  const chosenLabel = props.value === null ? undefined : known[props.value];
  const [q] = useDebouncedValue(search === chosenLabel ? "" : search.trim(), 300);
  const customers = useListCustomers({ pageSize: 20, sort: "NAME", ...(q ? { q } : {}) });
  const results: Option[] = (customers.data?.items ?? []).map((customer) => ({
    value: customer.id,
    label: [customer.name, customer.companyName].filter(Boolean).join(", "),
  }));
  const missing = results.filter((option) => known[option.value] !== option.label);
  if (missing.length > 0) {
    setKnown((current) => ({
      ...current,
      ...Object.fromEntries(missing.map((option) => [option.value, option.label])),
    }));
  }
  const selected =
    props.value !== null && !results.some((option) => option.value === props.value)
      ? [{ value: props.value, label: known[props.value] ?? props.value }]
      : [];

  return (
    <Select
      label={props.label}
      placeholder={props.placeholder}
      clearable
      searchable
      searchValue={search}
      onSearchChange={setSearch}
      // The server already filtered
      filter={({ options }) => options}
      value={props.value}
      onChange={props.onChange}
      data={[...selected, ...results]}
      {...selectState(customers)}
    />
  );
}
