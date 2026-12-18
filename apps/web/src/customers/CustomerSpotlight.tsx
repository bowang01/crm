import { Badge, Button, Group, Kbd, Loader, Text } from "@mantine/core";
import { useDebouncedValue } from "@mantine/hooks";
import { Spotlight, spotlight } from "@mantine/spotlight";
import { Search } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router";
import { useListCustomers } from "../api/generated/endpoints/customer-controller/customer-controller";
import { apiErrorKey } from "../api/http";

const RESULTS = 8;

/**
 * Ctrl K (Cmd K on a Mac) search in the top bar. Searches the customers the member may see, on the
 * server, by name, company, phone or email; later sprints add leads and projects.
 */
export function CustomerSpotlight() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const [query, setQuery] = useState("");
  const [q] = useDebouncedValue(query.trim(), 250);
  const customers = useListCustomers(
    { q, pageSize: RESULTS },
    { query: { enabled: q.length > 0 } },
  );

  let content;
  if (q.length === 0) {
    content = <Spotlight.Empty>{t("spotlight.typeMore")}</Spotlight.Empty>;
  } else if (customers.isError) {
    content = <Spotlight.Empty>{t(apiErrorKey(customers.error))}</Spotlight.Empty>;
  } else if (customers.data === undefined) {
    content = (
      <Spotlight.Empty>
        <Loader size="sm" aria-label={t("common.loading")} />
      </Spotlight.Empty>
    );
  } else if (customers.data.items.length === 0) {
    content = <Spotlight.Empty>{t("spotlight.nothingFound")}</Spotlight.Empty>;
  } else {
    content = customers.data.items.map((customer) => (
      <Spotlight.Action
        key={customer.id}
        onClick={() => {
          void navigate(`/customers/${customer.id}`);
        }}
      >
        <Group justify="space-between" wrap="nowrap" w="100%">
          <div>
            <Text size="sm">{customer.name}</Text>
            <Text size="xs" c="dimmed">
              {[customer.companyName, customer.phone, customer.email].filter(Boolean).join(" · ")}
            </Text>
          </div>
          {customer.owner === undefined && (
            <Badge variant="light" color="gray" size="sm">
              {t("customer.enquiryOnly")}
            </Badge>
          )}
        </Group>
      </Spotlight.Action>
    ));
  }

  return (
    <>
      <Button
        variant="default"
        color="gray"
        leftSection={<Search size={16} />}
        rightSection={<Kbd size="xs">{t("spotlight.shortcut")}</Kbd>}
        onClick={spotlight.open}
        visibleFrom="sm"
        fw={400}
        c="dimmed"
      >
        {t("spotlight.open")}
      </Button>
      <Spotlight.Root
        query={query}
        onQueryChange={setQuery}
        shortcut={["mod + K"]}
        scrollable
        maxHeight={420}
      >
        <Spotlight.Search
          placeholder={t("spotlight.placeholder")}
          // The same limit as the search on the server
          maxLength={100}
          aria-label={t("spotlight.placeholder")}
          leftSection={<Search size={18} />}
        />
        <Spotlight.ActionsList>{content}</Spotlight.ActionsList>
      </Spotlight.Root>
    </>
  );
}
