import { Accordion, Anchor, Group, Loader, Stack, Tabs, Text } from "@mantine/core";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";
import { useListActivities } from "../api/generated/endpoints/activity-controller/activity-controller";
import { useListRecordConversations } from "../api/generated/endpoints/inbox-controller/inbox-controller";
import type { ActivityResponse } from "../api/generated/model";
import { useFormatDateTime } from "../shared/format";
import { ActivityModal } from "./ActivityModal";
import {
  ACTIVITY_CATEGORIES,
  type ActivityCategory,
  categoryOf,
  countByCategory,
  emailThreads,
} from "./activityGroups";
import { ActivityItem, ActivityPanel } from "./RecordWork";
import type { WorkSubject } from "./workCache";

const PAGE_SIZE = 100;

/**
 * A record's activity by kind, for the drawer of the action rail: All is the timeline with the button to log one;
 * each kind has its own tab, and emails are grouped by the conversation they came from.
 */
export function ActivityTabs({ subject }: { subject: WorkSubject }) {
  const { t } = useTranslation();
  const activities = useListActivities({ ...subject, pageSize: PAGE_SIZE });
  const [tab, setTab] = useState<string | null>("ALL");
  const [editing, setEditing] = useState<ActivityResponse | null>(null);
  const items = activities.data?.items ?? [];
  const counts = countByCategory(items);
  const label = (category: ActivityCategory) =>
    category === "MEETING" ? t("activity.meeting") : t(`activity.types.${category}`);

  return (
    <>
      <Tabs value={tab} onChange={setTab} keepMounted={false}>
        <Tabs.List>
          <Tabs.Tab value="ALL">
            {t("activity.all")} ({activities.data?.total ?? 0})
          </Tabs.Tab>
          {ACTIVITY_CATEGORIES.map((category) => (
            <Tabs.Tab key={category} value={category} disabled={counts[category] === 0}>
              {label(category)} ({counts[category]})
            </Tabs.Tab>
          ))}
        </Tabs.List>
        <Tabs.Panel value="ALL" pt="md">
          <ActivityPanel subject={subject} />
        </Tabs.Panel>
        {ACTIVITY_CATEGORIES.map((category) => {
          const ofCategory = items.filter((activity) => categoryOf(activity) === category);
          return (
            <Tabs.Panel key={category} value={category} pt="md">
              {category === "EMAIL" ? (
                <EmailsByConversation subject={subject} emails={ofCategory} onEdit={setEditing} />
              ) : (
                <ActivityList activities={ofCategory} onEdit={setEditing} />
              )}
            </Tabs.Panel>
          );
        })}
      </Tabs>
      {editing !== null && (
        <ActivityModal
          subject={subject}
          activity={editing}
          onClose={() => {
            setEditing(null);
          }}
        />
      )}
    </>
  );
}

function ActivityList(props: {
  activities: ActivityResponse[];
  onEdit: (activity: ActivityResponse) => void;
}) {
  return (
    <Stack gap="md">
      {props.activities.map((activity) => (
        <ActivityItem
          key={activity.id}
          activity={activity}
          onEdit={() => {
            props.onEdit(activity);
          }}
        />
      ))}
    </Stack>
  );
}

/** One fold per conversation, newest first and all folded, with a link to it in the inbox; the rest under Other emails. */
function EmailsByConversation(props: {
  subject: WorkSubject;
  emails: ActivityResponse[];
  onEdit: (activity: ActivityResponse) => void;
}) {
  const { t } = useTranslation();
  const formatDateTime = useFormatDateTime();
  const conversations = useListRecordConversations({ ...props.subject, pageSize: PAGE_SIZE });
  if (conversations.isPending) {
    return <Loader size="xs" aria-label={t("common.loading")} />;
  }
  // Without the conversations the emails still show, in one list
  const { threads, other } = emailThreads(props.emails, conversations.data?.items ?? []);

  return (
    // Every group starts folded; the heads show subject, address, count and time
    <Accordion multiple variant="separated" defaultValue={[]}>
      {threads.map(({ conversation, activities }) => (
        <Accordion.Item key={conversation.id} value={conversation.id}>
          <Accordion.Control>
            <Text size="sm" fw={600} lineClamp={1}>
              {conversation.subject ?? t("activity.noSubject")}
            </Text>
            <Text size="xs" c="dimmed">
              {[
                conversation.outsideEmail,
                t("activity.emails", { count: activities.length }),
                formatDateTime(conversation.lastMessageAt),
              ].join(" · ")}
            </Text>
          </Accordion.Control>
          <Accordion.Panel>
            <Stack gap="md">
              <ActivityList activities={activities} onEdit={props.onEdit} />
              <Group>
                <Anchor component={Link} to={`/inbox/${conversation.id}`} size="sm">
                  {t("activity.openConversation")}
                </Anchor>
              </Group>
            </Stack>
          </Accordion.Panel>
        </Accordion.Item>
      ))}
      {other.length > 0 && (
        <Accordion.Item value="other">
          <Accordion.Control>
            <Text size="sm" fw={600}>
              {t("activity.otherEmails")}
            </Text>
            <Text size="xs" c="dimmed">
              {t("activity.emails", { count: other.length })}
            </Text>
          </Accordion.Control>
          <Accordion.Panel>
            <ActivityList activities={other} onEdit={props.onEdit} />
          </Accordion.Panel>
        </Accordion.Item>
      )}
    </Accordion>
  );
}
