import { Loader } from "@mantine/core";
import { useTranslation } from "react-i18next";
import { apiErrorKey } from "../api/http";

/** Props for a Select whose options come from a query: a spinner while loading, the error when it fails. */
export function useSelectState() {
  const { t } = useTranslation();
  return (query: { isFetching: boolean; isError: boolean; error: unknown }) => ({
    rightSection: query.isFetching ? <Loader size={14} /> : undefined,
    error: query.isError ? t(apiErrorKey(query.error)) : undefined,
  });
}
