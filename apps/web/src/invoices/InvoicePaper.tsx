import { Group, SimpleGrid, Table, Text } from "@mantine/core";
import type { ReactNode } from "react";
import { useTranslation } from "react-i18next";
import type { InvoiceFormResponseHiddenFieldsItem as FormField } from "../api/generated/model";
import { useFormatMoney } from "../shared/format";

/** The fields above the lines, in Xero's order. */
export function InvoiceFields({ children }: { children: ReactNode }) {
  return (
    <SimpleGrid cols={{ base: 1, xs: 2, sm: 3, lg: 6 }} spacing="sm">
      {children}
    </SimpleGrid>
  );
}

/**
 * The table of the lines with Xero's columns in Xero's order. Each row has to leave out the hidden fields too.
 * tracking holds the names of the tracking categories, which are columns of their own.
 */
export function InvoiceTable({
  hidden,
  tracking,
  currency,
  editable = false,
  children,
}: {
  hidden: FormField[];
  tracking: string[];
  currency: string;
  editable?: boolean;
  children: ReactNode;
}) {
  const { t } = useTranslation();
  const shows = (field: FormField) => !hidden.includes(field);
  return (
    <Table.ScrollContainer minWidth={1100} type="native">
      <Table withTableBorder withColumnBorders verticalSpacing={editable ? 2 : "xs"}>
        <Table.Thead bg="gray.0">
          <Table.Tr>
            {shows("ITEM") && <Table.Th w={130}>{t("invoice.item")}</Table.Th>}
            <Table.Th miw={220}>{t("invoice.description")}</Table.Th>
            <Table.Th w={80} ta="right">
              {t("invoice.quantity")}
            </Table.Th>
            <Table.Th w={110} ta="right">
              {t("invoice.price")}
            </Table.Th>
            {shows("DISCOUNT") && (
              <Table.Th w={80} ta="right">
                {t("invoice.discount")}
              </Table.Th>
            )}
            {shows("ACCOUNT") && <Table.Th w={150}>{t("invoice.account")}</Table.Th>}
            {shows("TAX_RATE") && <Table.Th w={150}>{t("invoice.taxRate")}</Table.Th>}
            {shows("TAX_AMOUNT") && (
              <Table.Th w={105} ta="right">
                {t("invoice.taxAmount")}
              </Table.Th>
            )}
            {shows("TRACKING") &&
              tracking.map((name) => (
                <Table.Th key={name} w={125}>
                  {name}
                </Table.Th>
              ))}
            <Table.Th w={125} ta="right">
              {t("invoice.amountIn", { currency })}
            </Table.Th>
            {editable && <Table.Th w={40} />}
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody>{children}</Table.Tbody>
      </Table>
    </Table.ScrollContainer>
  );
}

/** One line of the totals at the bottom right. */
export function TotalRow({
  label,
  amount,
  strong = false,
}: {
  label: string;
  amount: number;
  strong?: boolean;
}) {
  const formatMoney = useFormatMoney();
  return (
    <Group justify="space-between" w={320} maw="100%">
      <Text size={strong ? "lg" : "sm"} fw={strong ? 700 : 400}>
        {label}
      </Text>
      <Text size={strong ? "lg" : "sm"} fw={strong ? 700 : 400}>
        {formatMoney(amount)}
      </Text>
    </Group>
  );
}
