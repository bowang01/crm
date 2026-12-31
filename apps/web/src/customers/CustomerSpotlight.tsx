import { ActionIcon, Badge, Button, Group, Kbd, Loader, Text } from "@mantine/core";
import { useDebouncedValue } from "@mantine/hooks";
import { Spotlight, spotlight } from "@mantine/spotlight";
import { Search } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router";
import { useListCustomers } from "../api/generated/endpoints/customer-controller/customer-controller";
import { useListLeads } from "../api/generated/endpoints/lead-controller/lead-controller";
import { apiErrorKey } from "../api/http";
import { useIsMobile } from "../shared/responsive";

const RESULTS = 8;

/**
 * Ctrl K (Cmd K on a Mac) search in the top bar. Searches the customers the member may see, on the
 * server, by name, company, phone or email, and the leads by job too; projects follow in Sprint 6.
 */
export function CustomerSpotlight() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const isMobile = useIsMobile();
  const [query, setQuery] = useState("");
  const [q] = useDebouncedValue(query.trim(), 250);
  const customers = useListCustomers(
    { q, pageSize: RESULTS },
    { query: { enabled: q.length > 0 } },
  );

  const leads = useListLeads({ q, pageSize: RESULTS }, { query: { enabled: q.length > 0 } });

  let content;
  if (q.length === 0) {
    content = <Spotlight.Empty>{t("spotlight.typeMore")}</Spotlight.Empty>;
  } else if (customers.isError || leads.isError) {
    content = (
      <Spotlight.Empty>
        {t(apiErrorKey(customers.isError ? customers.error : leads.error))}
      </Spotlight.Empty>
    );
  } else if (customers.data === undefined || leads.data === undefined) {
    content = (
      <Spotlight.Empty>
        <Loader size="sm" aria-label={t("common.loading")} />
      </Spotlight.Empty>
    );
  } else if (customers.data.items.length === 0 && leads.data.items.length === 0) {
    content = <Spotlight.Empty>{t("spotlight.nothingFound")}</Spotlight.Empty>;
  } else {
    const customerActions = customers.data.items.map((customer) => (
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
    const leadActions = leads.data.items.map((lead) => (
      <Spotlight.Action
        key={lead.id}
        onClick={() => {
          void navigate(`/leads/${lead.id}`);
        }}
      >
        <Group justify="space-between" wrap="nowrap" w="100%">
          <div>
            <Text size="sm">{lead.name}</Text>
            <Text size="xs" c="dimmed">
              {[lead.personName, lead.companyName, lead.phone].filter(Boolean).join(" · ")}
            </Text>
          </div>
          <Badge variant="light" color={lead.stage.color} size="sm">
            {lead.stage.name}
          </Badge>
        </Group>
      </Spotlight.Action>
    ));
    content = (
      <>
        {customerActions.length > 0 && (
          <Spotlight.ActionsGroup label={t("spotlight.customers")}>
            {customerActions}
          </Spotlight.ActionsGroup>
        )}
        {leadActions.length > 0 && (
          <Spotlight.ActionsGroup label={t("spotlight.leads")}>
            {leadActions}
          </Spotlight.ActionsGroup>
        )}
      </>
    );
  }

  return (
    <>
      {isMobile ? (
        <ActionIcon size="lg" aria-label={t("spotlight.open")} onClick={spotlight.open}>
          <Search size={18} />
        </ActionIcon>
      ) : (
        <Button
          variant="default"
          color="gray"
          leftSection={<Search size={16} />}
          rightSection={<Kbd size="xs">{t("spotlight.shortcut")}</Kbd>}
          onClick={spotlight.open}
          fw={400}
          c="dimmed"
          w={{ base: 220, md: 320 }}
          justify="space-between"
          styles={{ label: { flex: 1 } }}
          bg="var(--crm-page-bg)"
        >
          {t("spotlight.open")}
        </Button>
      )}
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
