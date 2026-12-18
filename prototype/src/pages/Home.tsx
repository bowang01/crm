import { Anchor, Card, Group, Progress, SimpleGrid, Text, ThemeIcon, Tooltip } from "@mantine/core";
import { type LucideIcon, Percent, TrendingUp, Trophy, Users } from "lucide-react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router";
import { MeetingCalendar } from "../calendar";
import { formatDay, formatMoney, formatWholeMoney, useTime, withGst } from "../format";
import { TaskItem, useMyTasks } from "../history";
import { isClosedStage, isOverdue, type Lead } from "../model";
import { MeetingItem, useTodaysMeetings } from "../meetings";
import { userName, useStore } from "../store";
import { Muted, NameAvatar, Notice, PageBody, PageHeader, Panel, StageTag, TextLink } from "../ui";

const FOLLOW_UP_LIMIT = 5;
const sumOf = (leads: Lead[]) => leads.reduce((sum, l) => sum + (l.amount ?? 0), 0);

/** The figures follow the access scope: own, team or the whole business. Tasks are always one's own. */
export function Home() {
  const { t } = useTranslation();
  const store = useStore();
  const time = useTime();
  const { groups } = useMyTasks();
  const meetings = useTodaysMeetings();

  const isEmpty = store.pageState === "empty";
  const leads = isEmpty ? [] : store.leads;
  const poolSize = isEmpty ? 0 : store.pool.length;
  const today = time.today();

  const open = leads.filter((l) => !isClosedStage(l.stage));
  const quoted = open.filter((l) => l.amount !== undefined);
  const won = leads.filter(
    (l) => l.stage === "WON" && l.closedAt !== undefined && time.isThisMonth(l.closedAt),
  );
  // Disqualified leads were never a real chance, so they do not count.
  const wonCount = leads.filter((l) => l.stage === "WON").length;
  const lostCount = leads.filter((l) => l.stage === "LOST").length;
  const decided = wonCount + lostCount;

  const stages = store.openStages.map(({ id: stage, name }) => {
    const rows = open.filter((l) => l.stage === stage);
    return { stage, name, count: rows.length, amount: sumOf(rows) };
  });
  const openTotal = sumOf(quoted);
  const highest = Math.max(1, ...stages.map((s) => s.amount));

  // Missed closing dates first, then leads that are still at the first stage, the longest wait on top.
  const late = open
    .filter((l) => l.expectedCloseDate !== undefined && l.expectedCloseDate < today)
    .sort((a, b) => (a.expectedCloseDate ?? "").localeCompare(b.expectedCloseDate ?? ""));
  const waiting = open
    .filter((l) => l.stage === store.openStages[0]?.id && !late.includes(l))
    .sort((a, b) => a.createdAt.localeCompare(b.createdAt));
  const followUps = [...late, ...waiting];

  const unpaid = isEmpty ? [] : store.invoices.filter((x) => isOverdue(x, today));
  const due = [...groups.overdue, ...groups.today];
  const hour = time.hour();
  const greeting = hour < 12 ? "morning" : hour < 18 ? "afternoon" : "evening";

  return (
    <>
      <PageHeader
        title={t(`home.${greeting}`, { name: userName(store.me.userId).split(" ")[0] ?? "" })}
        subtitle={`${time.longToday()}. ${t(`home.scope.${store.can.scope}`)}.`}
      />
      <PageBody>
        <SimpleGrid cols={store.can.pool ? 4 : 3} mb="md">
          <Tile
            to="/leads?stage=OPEN_QUOTES"
            icon={TrendingUp}
            color="indigo"
            label={t("home.openQuotes")}
            value={formatWholeMoney(openTotal)}
            note={t("home.leads", { count: quoted.length })}
          />
          <Tile
            to="/leads?stage=WON_THIS_MONTH"
            icon={Trophy}
            color="teal"
            label={t("home.wonThisMonth")}
            value={formatWholeMoney(sumOf(won))}
            note={t("home.leads", { count: won.length })}
          />
          <Tile
            to="/leads"
            icon={Percent}
            color="orange"
            label={t("home.winRate")}
            value={decided ? `${Math.round((wonCount / decided) * 100)}%` : "–"}
            note={
              decided
                ? t("home.winRateNote", { won: wonCount, lost: lostCount })
                : t("home.noClosed")
            }
          />
          {store.can.pool && (
            <Tile
              to="/pool"
              icon={Users}
              color="grape"
              label={t("home.pool")}
              value={String(poolSize)}
              note={t("home.poolNote")}
            />
          )}
        </SimpleGrid>
        <MeetingCalendar />
        <div className="detail-grid">
          <div className="stack">
            <Panel title={t("home.pipeline")} extra={<Muted>{t("home.exclGst")}</Muted>}>
              <ul className="pipeline">
                {stages.map(({ stage, name, count, amount }) => (
                  <li key={stage}>
                    <Tooltip
                      disabled={amount === 0}
                      label={t("home.share", {
                        stage: name,
                        amount: formatMoney(amount),
                        percent: Math.round((amount / Math.max(1, openTotal)) * 100),
                      })}
                    >
                      <Link to={`/leads?stage=${stage}`}>
                        <span>{name}</span>
                        <Muted>{t("home.leads", { count })}</Muted>
                        <Progress
                          className="pipeline-track"
                          size="lg"
                          radius="xl"
                          value={(amount / highest) * 100}
                          aria-label={name}
                        />
                        <span className="pipeline-amount">
                          {amount > 0 ? formatMoney(amount) : t("home.noQuotes")}
                        </span>
                      </Link>
                    </Tooltip>
                  </li>
                ))}
              </ul>
            </Panel>
            <Panel title={t("home.followUp")} count={followUps.length}>
              {followUps.length === 0 && <Muted>{t("home.nothingToFollowUp")}</Muted>}
              <ul className="rows">
                {followUps.slice(0, FOLLOW_UP_LIMIT).map((l) => (
                  <Group component="li" key={l.id} gap="sm" wrap="nowrap">
                    <NameAvatar name={l.name} size={40} />
                    <Text component="div" size="sm" flex={1} miw={0}>
                      <TextLink to={`/leads/${l.id}`}>{l.projectName}</TextLink>
                      <div className="row-sub">
                        <span>{l.name}</span>
                        <span className={late.includes(l) ? "overdue" : undefined}>
                          {late.includes(l)
                            ? t("home.closeMissed", { date: formatDay(l.expectedCloseDate ?? "") })
                            : t("home.waiting", { date: time.date(l.createdAt) })}
                        </span>
                        {l.ownerId !== store.me.userId && <span>{userName(l.ownerId)}</span>}
                      </div>
                    </Text>
                    <StageTag stage={l.stage} />
                  </Group>
                ))}
              </ul>
              {followUps.length > FOLLOW_UP_LIMIT && (
                <Text size="sm" mt="md" c="dimmed">
                  {t("home.more", { count: followUps.length - FOLLOW_UP_LIMIT })}{" "}
                  <TextLink plain to="/leads?stage=OPEN">
                    {t("home.allOpen")}
                  </TextLink>
                </Text>
              )}
            </Panel>
          </div>
          <div className="stack">
            {unpaid.length > 0 && (
              <Panel title={t("invoice.overdueTitle")} count={unpaid.length} danger>
                <ul className="rows">
                  {unpaid.map((x) => (
                    <li key={x.id}>
                      <div className="row-line">
                        <TextLink
                          to={x.projectId ? `/projects/${x.projectId}` : `/leads/${x.leadId}`}
                        >
                          {x.number}
                        </TextLink>
                        <span className="number">{formatMoney(withGst(x.amount))}</span>
                      </div>
                      <div className="row-sub">
                        <span>{x.description}</span>
                        <span className="overdue">
                          {t("invoice.dueOn", { date: formatDay(x.dueDate) })}
                        </span>
                      </div>
                    </li>
                  ))}
                </ul>
              </Panel>
            )}
            <Panel title={t("meeting.today")} count={meetings.length}>
              {meetings.length === 0 && <Muted>{t("meeting.noneToday")}</Muted>}
              <ul className="rows">
                {meetings.map((m) => (
                  <MeetingItem key={m.id} meeting={m} detailed />
                ))}
              </ul>
            </Panel>
            <Panel
              title={t("home.tasks")}
              count={due.length}
              extra={
                <Anchor component={Link} to="/tasks" size="sm">
                  {t("home.allTasks")}
                </Anchor>
              }
            >
              {due.length === 0 && <Notice title={t("home.noTasks")} />}
              <ul className="task-list">
                {due.map((k) => (
                  <TaskItem key={k.id} task={k} detailed />
                ))}
              </ul>
            </Panel>
          </div>
        </div>
      </PageBody>
    </>
  );
}

function Tile(props: {
  to: string;
  icon: LucideIcon;
  color: string;
  label: string;
  value: string;
  note: string;
}) {
  return (
    <Card component={Link} to={props.to} className="tile" p="lg">
      <Group justify="space-between" align="flex-start" wrap="nowrap">
        <div>
          <Text size="sm" c="dimmed">
            {props.label}
          </Text>
          <Text fz={26} fw={700} lh={1.4}>
            {props.value}
          </Text>
          <Text size="xs" c="dimmed">
            {props.note}
          </Text>
        </div>
        <ThemeIcon variant="light" color={props.color} size={40}>
          <props.icon size={20} />
        </ThemeIcon>
      </Group>
    </Card>
  );
}
