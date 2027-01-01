import { Select, type SelectProps } from "@mantine/core";
import { useDebouncedValue } from "@mantine/hooks";
import { useState } from "react";
import { useListMembers } from "../api/generated/endpoints/member-controller/member-controller";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import type { ListMembersReach } from "../api/generated/model";
import { useSelectState } from "./selectState";

interface Option {
  value: string;
  label: string;
}

/**
 * Chooses an active member, searched on the server by name, so large teams are not cut off. With reach
 * CREATE or HAND_OVER only the members the role may create records for, or hand work over to, are offered.
 */
export function MemberSelect(props: {
  value: string | null;
  onChange: (value: string | null) => void;
  reach?: ListMembersReach;
  label?: string;
  description?: string;
  placeholder?: string;
  "aria-label"?: string;
  w?: SelectProps["w"];
  clearable?: boolean;
  /** Options that are not members, shown after them (e.g. nobody). */
  extraOptions?: Option[];
  /** Label of the signed-in member, e.g. "Tom Baker (me)". */
  meLabel?: (name: string) => string;
  /** A member not to offer, e.g. the one being deactivated. */
  excludeId?: string;
  error?: SelectProps["error"];
  required?: boolean;
}) {
  const me = useGetSession().data?.user;
  const selectState = useSelectState();
  const [search, setSearch] = useState("");
  // Labels of members seen before, so the chosen one keeps its name while another search is shown
  const [known, setKnown] = useState<Record<string, string>>({});
  // The input shows the chosen name after a choice; that is not a search
  const chosenLabel = props.value === null ? undefined : known[props.value];
  const [q] = useDebouncedValue(search === chosenLabel ? "" : search.trim(), 300);
  const members = useListMembers({
    pageSize: 20,
    ...(props.reach ? { reach: props.reach } : {}),
    ...(q ? { q } : {}),
  });
  const label = (id: string, name: string) =>
    id === me?.id && props.meLabel ? props.meLabel(name) : name;
  const results: Option[] = (members.data?.items ?? [])
    .filter((member) => member.id !== props.excludeId)
    .map((member) => ({
      value: member.id,
      label: label(member.id, member.name),
    }));
  const missing = results.filter((option) => known[option.value] !== option.label);
  if (missing.length > 0) {
    setKnown((current) => ({
      ...current,
      ...Object.fromEntries(missing.map((option) => [option.value, option.label])),
    }));
  }
  const selected =
    props.value !== null &&
    !results.some((option) => option.value === props.value) &&
    !props.extraOptions?.some((option) => option.value === props.value)
      ? [{ value: props.value, label: known[props.value] ?? props.value }]
      : [];

  const state = selectState(members);
  return (
    <Select
      label={props.label}
      description={props.description}
      placeholder={props.placeholder}
      aria-label={props["aria-label"]}
      w={props.w}
      required={props.required}
      clearable={props.clearable}
      allowDeselect={props.clearable ?? false}
      searchable
      searchValue={search}
      onSearchChange={setSearch}
      // The server already filtered by name
      filter={({ options }) => options}
      value={props.value}
      onChange={props.onChange}
      data={[...selected, ...results, ...(props.extraOptions ?? [])]}
      {...state}
      // A failed search outranks the form's own error
      error={state.error ?? props.error}
    />
  );
}
