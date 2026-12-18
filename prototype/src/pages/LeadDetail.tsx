import {
  ActionIcon,
  Alert,
  Badge,
  Button,
  Group,
  Menu,
  NumberInput,
  Select,
  Text,
  Textarea,
  Timeline,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { CircleCheck, CircleX, EllipsisVertical, Info } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate, useParams } from "react-router";
import { DateField, FormModal, useRules } from "../forms";
import { formatDay, formatMoney, useTime, withGst } from "../format";
import { TaskPanel } from "../history";
import { closingStage, isClosedStage, type Lead, type Stage } from "../model";
import { enquiryTypeName, sourceName, userName, useStore } from "../store";
import { ActionRail, type ActionTarget, InvoicePanel } from "../actions";
import { FilesPanel } from "../files";
import { MeetingPanel } from "../meetings";
import { QuotePanel } from "../quotes";
import { toast } from "../toast";
import {
  AccountLink,
  ComebackTag,
  ContactLines,
  Details,
  NotFound,
  PageBody,
  PageHeader,
  Panel,
  Person,
  PrivacyAlert,
  PrivacyStatus,
  StageTag,
  TextLink,
  TopDetails,
  useLater,
} from "../ui";

type Dialog = "quote" | "close" | "correct";

export function LeadDetail() {
  const { t } = useTranslation();
  const { id = "" } = useParams();
  const {
    leads,
    projects,
    stageChanges,
    companyOf,
    moveStage,
    leadComeback,
    leadStages,
    nextStage,
    stageName,
    can,
  } = useStore();
  const navigate = useNavigate();
  const time = useTime();
  const later = useLater();
  const [dialog, setDialog] = useState<Dialog>();

  const back = { to: "/leads", label: t("lead.title") };
  const lead = leads.find((l) => l.id === id);
  if (!lead) return <NotFound back={back} />;

  const { stage } = lead;
  const closed = isClosedStage(stage);
  const next = nextStage(stage);
  const closing = closingStage(lead);
  const project = projects.find((p) => p.id === lead.projectId);
  const links = closed
    ? undefined
    : { leadId: id, accountId: lead.accountId, contactId: lead.contactId };
  const history = stageChanges
    .filter((h) => h.leadId === id)
    .sort((a, b) => b.createdAt.localeCompare(a.createdAt));
  const overdue =
    !closed && lead.expectedCloseDate !== undefined && lead.expectedCloseDate < time.today();

  const company = companyOf(lead);
  const closeDate = lead.expectedCloseDate && (
    <span className={overdue ? "overdue" : undefined}>{formatDay(lead.expectedCloseDate)}</span>
  );

  const win = () => navigate(`/leads/${id}/win`);
  const needsQuote = (to: Stage) =>
    lead.amount === undefined && leadStages.some((s) => s.id === to && s.needsQuote);
  const advance = (to: Stage) => {
    if (to === "WON") win();
    else if (needsQuote(to)) setDialog("quote");
    else {
      moveStage(id, to);
      toast.success(t("lead.moved", { stage: stageName(to) }));
    }
  };

  const target: ActionTarget = {
    by: "leadId",
    id,
    links: { leadId: id, accountId: lead.accountId, contactId: lead.contactId },
    title: lead.projectName,
    person: lead.name,
    phone: lead.phone,
    email: lead.email,
    amount: lead.amount,
    place: lead.siteAddress,
    closed,
  };

  return (
    <>
      <PageHeader
        back={back}
        title={lead.projectName}
        subtitle={[lead.name, company].filter(Boolean).join(", ")}
        tags={
          <>
            <StageTag stage={stage} />
            <ComebackTag value={leadComeback(lead)} />
          </>
        }
        actions={
          stage !== "WON" && (
            <>
              {next && (
                <Button onClick={() => advance(next)}>
                  {next === "WON"
                    ? t("lead.markWon")
                    : needsQuote(next)
                      ? t("lead.addQuote")
                      : t("lead.moveTo", { stage: stageName(next) })}
                </Button>
              )}
              {next && next !== "WON" && (
                <Button variant="default" onClick={win}>
                  {t("lead.markWon")}
                </Button>
              )}
              {closing === "LOST" && (
                <Button variant="default" onClick={() => setDialog("close")}>
                  {t("lead.markLost")}
                </Button>
              )}
              <Menu position="bottom-end">
                <Menu.Target>
                  <ActionIcon variant="default" size={36} aria-label={t("common.more")}>
                    <EllipsisVertical size={16} />
                  </ActionIcon>
                </Menu.Target>
                <Menu.Dropdown>
                  {!closed && (
                    <>
                      <Menu.Item onClick={later}>{t("common.edit")}</Menu.Item>
                    </>
                  )}
                  {can.correct && (
                    <Menu.Item onClick={() => setDialog("correct")}>{t("lead.correct")}</Menu.Item>
                  )}
                  {closing === "DISQUALIFIED" && (
                    <Menu.Item color="red" onClick={() => setDialog("close")}>
                      {t("lead.disqualify")}
                    </Menu.Item>
                  )}
                  {can.delete && (
                    <Menu.Item color="red" onClick={later}>
                      {t("common.delete")}
                    </Menu.Item>
                  )}
                </Menu.Dropdown>
              </Menu>
            </>
          )
        }
      />
      <PageBody>
        <div className="with-rail">
          <div className="stack">
            {stage === "WON" && (
              <Alert
                color="teal"
                icon={<CircleCheck />}
                title={t(project ? "lead.wonBanner" : "lead.wonDeleted", {
                  date: time.date(lead.closedAt ?? ""),
                })}
              >
                <Group gap="md" fz="sm">
                  {project && (
                    <TextLink to={`/projects/${project.id}`}>{t("lead.openProject")}</TextLink>
                  )}
                  {lead.accountId && <AccountLink id={lead.accountId} />}
                </Group>
              </Alert>
            )}
            {closed && stage !== "WON" && (
              <Alert
                color={stage === "LOST" ? "red" : "gray"}
                icon={stage === "LOST" ? <CircleX /> : <Info />}
                title={t(stage === "LOST" ? "lead.lostBanner" : "lead.disqualifiedBanner")}
              >
                {lead.closedReason}
              </Alert>
            )}
            {lead.privacyNotice === "PENDING" && !closed && (
              <div>
                <PrivacyAlert kind="leads" id={id} name={lead.name} />
              </div>
            )}
            <TopDetails
              title={t("lead.details")}
              extra={
                !closed &&
                lead.amount !== undefined && (
                  <Button size="xs" variant="default" onClick={() => setDialog("quote")}>
                    {t("lead.editQuote")}
                  </Button>
                )
              }
              items={[
                [t("lead.amount"), lead.amount !== undefined && formatMoney(lead.amount)],
                [t("lead.inclGst"), lead.amount !== undefined && formatMoney(withGst(lead.amount))],
                [t("lead.closeDate"), closeDate],
                [t("lead.targetDate"), lead.targetDate && formatDay(lead.targetDate)],
                [t("common.owner"), <Person name={userName(lead.ownerId)} size={20} />],
                [t("enquiryType.label"), lead.enquiryType && enquiryTypeName(lead.enquiryType)],
                [t("lead.siteAddress"), lead.siteAddress],
                [
                  t("common.source"),
                  [sourceName(lead.source), lead.sourceDetail].filter(Boolean).join(", "),
                ],
                [t("common.created"), time.date(lead.createdAt)],
              ]}
              text={[t("lead.needs"), lead.remark]}
            />
            <div className="cards">
              <Panel title={t("lead.contactSection")}>
                <Person name={lead.name} sub={lead.title} size={44} />
                <ContactLines phone={lead.phone} email={lead.email} />
                <Details
                  items={[
                    [t("customers.one"), <AccountLink id={lead.accountId} />],
                    [t("lead.company"), company],
                    [
                      t("privacy.label"),
                      // Once won, the contact keeps track of the notice.
                      stage === "WON" && lead.contactId ? (
                        t("privacy.onContact")
                      ) : (
                        <PrivacyStatus
                          notice={lead.privacyNotice}
                          notifiedAt={lead.privacyNotifiedAt}
                        />
                      ),
                    ],
                  ]}
                />
              </Panel>
              <TaskPanel by="leadId" id={id} links={links} />
              <MeetingPanel
                by="leadId"
                id={id}
                links={links}
                defaults={{
                  title: t("meeting.defaultTitle", { name: lead.projectName }),
                  email: lead.email,
                  place: lead.siteAddress,
                }}
              />
              <FilesPanel by="leadId" id={id} links={links} />
              <QuotePanel by="leadId" id={id} />
              <Panel title={t("lead.history")}>
                <Timeline bulletSize={14} lineWidth={2}>
                  {history.map((h) => (
                    <Timeline.Item
                      key={h.id}
                      title={
                        <Group gap="xs" align="baseline">
                          <Text size="sm" fw={600}>
                            {h.from
                              ? t("lead.change", {
                                  from: stageName(h.from),
                                  to: stageName(h.to),
                                })
                              : t("common.created")}
                          </Text>
                          {h.isCorrection && <Badge color="orange">{t("lead.correction")}</Badge>}
                          <Text size="xs" c="dimmed">
                            {time.dateTime(h.createdAt)}
                          </Text>
                        </Group>
                      }
                    >
                      <Text size="sm" c="dimmed">
                        {[userName(h.byId), h.amount !== undefined && formatMoney(h.amount)]
                          .filter(Boolean)
                          .join(", ")}
                      </Text>
                      {h.reason && (
                        <Text size="sm" className="entry-text">
                          {h.reason}
                        </Text>
                      )}
                    </Timeline.Item>
                  ))}
                </Timeline>
              </Panel>
              <InvoicePanel target={target} />
            </div>
          </div>
          <ActionRail target={target} />
        </div>
      </PageBody>
      {dialog === "quote" && (
        <QuoteModal
          lead={lead}
          to={next && needsQuote(next) ? next : undefined}
          onClose={() => setDialog(undefined)}
        />
      )}
      {dialog === "close" && closing && (
        <CloseModal lead={lead} to={closing} onClose={() => setDialog(undefined)} />
      )}
      {dialog === "correct" && <CorrectModal lead={lead} onClose={() => setDialog(undefined)} />}
    </>
  );
}

interface DialogProps {
  lead: Lead;
  onClose: () => void;
}

/** Records the first quote, which moves the lead to the given stage, or changes a later one. */
export function QuoteModal({ lead, to, onClose }: DialogProps & { to?: Stage }) {
  const { t } = useTranslation();
  const { saveQuote } = useStore();
  const rules = useRules();
  const form = useForm({
    initialValues: {
      amount: (lead.amount ?? "") as number | string,
      closeDate: lead.expectedCloseDate ?? null,
    },
    validate: { amount: rules.required },
  });
  const amount = Number(form.values.amount);
  return (
    <FormModal
      title={to ? t("lead.addQuote") : t("lead.editQuote")}
      onClose={onClose}
      onSubmit={form.onSubmit(({ amount, closeDate }) => {
        saveQuote(
          lead.id,
          { amount: Number(amount), expectedCloseDate: closeDate ?? undefined },
          to,
        );
        toast.success(t("lead.quoteSaved"));
        onClose();
      })}
    >
      <NumberInput
        label={t("lead.amount")}
        description={
          amount ? t("lead.inclGstValue", { amount: formatMoney(withGst(amount)) }) : " "
        }
        inputWrapperOrder={["label", "input", "description", "error"]}
        required
        data-autofocus
        prefix="$"
        thousandSeparator=","
        min={0}
        decimalScale={2}
        hideControls
        {...form.getInputProps("amount")}
      />
      <DateField label={t("lead.closeDate")} {...form.getInputProps("closeDate")} />
    </FormModal>
  );
}

function CloseModal({ lead, to, onClose }: DialogProps & { to: "LOST" | "DISQUALIFIED" }) {
  const { t } = useTranslation();
  const { moveStage, stageName } = useStore();
  const rules = useRules();
  const form = useForm({ initialValues: { reason: "" }, validate: { reason: rules.required } });
  const lost = to === "LOST";
  return (
    <FormModal
      title={lost ? t("lead.lostTitle") : t("lead.disqualifyTitle")}
      okText={lost ? t("lead.markLost") : t("lead.disqualify")}
      danger
      onClose={onClose}
      onSubmit={form.onSubmit(({ reason }) => {
        moveStage(lead.id, to, reason);
        toast.success(t("lead.moved", { stage: stageName(to) }));
        onClose();
      })}
    >
      <Text size="sm">{lost ? t("lead.lostText") : t("lead.disqualifyText")}</Text>
      <Textarea
        label={t("lead.reason")}
        required
        data-autofocus
        rows={3}
        maxLength={500}
        {...form.getInputProps("reason")}
      />
    </FormModal>
  );
}

function CorrectModal({ lead, onClose }: DialogProps) {
  const { t } = useTranslation();
  const { moveStage, stageName, leadStages, nextStage } = useStore();
  const rules = useRules();
  const form = useForm({
    initialValues: { to: null as Stage | null, reason: "" },
    validate: {
      to: rules.required,
      reason: (v, { to }) => (to && isClosedStage(to) ? rules.required(v) : null),
    },
  });
  const { to } = form.values;
  const { stage } = lead;
  // Normal moves have their own buttons, winning creates records, and later stages need a quote.
  const options = leadStages.filter(
    ({ id: s, needsQuote }) =>
      s !== stage &&
      s !== "WON" &&
      s !== nextStage(stage) &&
      s !== closingStage(lead) &&
      (lead.amount !== undefined || (!needsQuote && s !== "LOST")),
  );

  return (
    <FormModal
      title={t("lead.correct")}
      okText={t("lead.correct")}
      onClose={onClose}
      onSubmit={form.onSubmit(({ to, reason }) => {
        if (!to) return;
        moveStage(lead.id, to, isClosedStage(to) ? reason : undefined, true);
        toast.success(t("lead.corrected", { stage: stageName(to) }));
        onClose();
      })}
    >
      <Text size="sm">{t("lead.correctText")}</Text>
      <Select
        label={t("lead.stage")}
        required
        data={options.map((s) => ({ value: s.id, label: s.name }))}
        {...form.getInputProps("to")}
      />
      {to && isClosedStage(to) && (
        <Textarea
          label={t("lead.reason")}
          required
          rows={3}
          maxLength={500}
          {...form.getInputProps("reason")}
        />
      )}
      {isClosedStage(stage) && to && !isClosedStage(to) && (
        <Alert icon={<Info />}>{t("lead.reopenText")}</Alert>
      )}
    </FormModal>
  );
}
