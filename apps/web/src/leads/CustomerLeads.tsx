import { Anchor, Button, Card, Group, Loader, Stack, Text, Title } from "@mantine/core";
import { Plus } from "lucide-react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";
import { useListLeads } from "../api/generated/endpoints/lead-controller/lead-controller";
import { apiErrorKey } from "../api/http";
import { useFormatMoney } from "../shared/format";
import { LeadStageBadge } from "./LeadStageBadge";

const SHOWN = 20;

/** The leads of one customer that the member may open, newest first, with a way to add one. */
export function CustomerLeads({ customerId }: { customerId: string }) {
  const { t } = useTranslation();
  const formatMoney = useFormatMoney();
  const leads = useListLeads({ customerId, pageSize: SHOWN, sort: "CREATED", direction: "DESC" });

  return (
    <Card withBorder radius="md" padding="lg">
      <Group justify="space-between" mb="sm">
        <Title order={4}>{t("customer.leads")}</Title>
        <Button
          size="xs"
          variant="default"
          leftSection={<Plus size={14} />}
          component={Link}
          to={`/leads/new?customer=${customerId}`}
        >
          {t("lead.new")}
        </Button>
      </Group>
      {leads.isPending ? (
        <Loader size="xs" aria-label={t("common.loading")} />
      ) : leads.isError ? (
        <Text size="sm" c="red">
          {t(apiErrorKey(leads.error))}
        </Text>
      ) : leads.data.items.length === 0 ? (
        <Text size="sm" c="dimmed">
          {t("customer.noLeads")}
        </Text>
      ) : (
        <Stack gap="xs">
          {leads.data.items.map((lead) => (
            <Group key={lead.id} justify="space-between" wrap="nowrap">
              <div>
                <Anchor component={Link} to={`/leads/${lead.id}`} size="sm" fw={600}>
                  {lead.name}
                </Anchor>
                {lead.owner && (
                  <Text size="xs" c="dimmed">
                    {lead.owner.name}
                  </Text>
                )}
              </div>
              <Group gap="xs" wrap="nowrap">
                {lead.amount !== undefined && <Text size="sm">{formatMoney(lead.amount)}</Text>}
                <LeadStageBadge stage={lead.stage} />
              </Group>
            </Group>
          ))}
          {leads.data.total > SHOWN && (
            <Anchor component={Link} to="/leads?view=table" size="sm">
              {t("lead.showMore")}
            </Anchor>
          )}
        </Stack>
      )}
    </Card>
  );
}
