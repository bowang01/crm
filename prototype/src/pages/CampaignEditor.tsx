import {
  Alert,
  Button,
  Input,
  List,
  SegmentedControl,
  Select,
  Text,
  Textarea,
  TextInput,
} from "@mantine/core";
import { useForm } from "@mantine/form";
import { Info, Plus, TriangleAlert } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate, useParams } from "react-router";
import { DateTimeField, useRules } from "../forms";
import { useTime } from "../format";
import { type Campaign, type Channel, CHANNELS, type Repeat, REPEATS, smsParts } from "../model";
import { useStore } from "../store";
import { toast } from "../toast";
import { CampaignTag, NotFound, PageBody, PageHeader, Panel } from "../ui";
import { SegmentModal, useRuleText } from "./Campaigns";

export function CampaignEditor() {
  const { t } = useTranslation();
  const { id = "" } = useParams();
  const { campaigns } = useStore();
  const campaign = campaigns.find((c) => c.id === id);
  const back = { to: "/campaigns", label: t("campaign.title") };
  if (!campaign && id !== "new") return <NotFound back={back} />;
  return (
    <>
      <PageHeader
        back={back}
        title={campaign?.name ?? t("campaign.new")}
        tags={campaign && <CampaignTag status={campaign.status} />}
      />
      <PageBody>
        <Editor campaign={campaign} />
      </PageBody>
    </>
  );
}

function Editor({ campaign }: { campaign?: Campaign }) {
  const { t } = useTranslation();
  const { segments, audience, saveCampaign, me, tenant } = useStore();
  const navigate = useNavigate();
  const time = useTime();
  const ruleText = useRuleText();
  const rules = useRules();
  const [addingSegment, setAddingSegment] = useState(false);

  const sent = campaign?.status === "SENT";
  const running = campaign?.status === "SCHEDULED" || campaign?.status === "PAUSED";
  const form = useForm({
    initialValues: {
      name: campaign?.name ?? "",
      channel: (campaign?.channel ?? "EMAIL") as Channel,
      segmentId: campaign?.segmentId ?? null,
      subject: campaign?.subject ?? "",
      body: campaign?.body ?? "",
      repeat: (campaign?.repeat ?? "ONCE") as Repeat,
      sendAt: campaign?.sendAt ? time.wallClock(campaign.sendAt) : null,
    },
    validate: {
      name: rules.required,
      segmentId: rules.required,
      subject: (value, { channel }) => (channel === "EMAIL" ? rules.required(value) : null),
      body: rules.required,
      sendAt: rules.required,
    },
    enhanceGetInputProps: () => ({ disabled: sent }),
  });

  const { channel, segmentId, repeat } = form.values;
  const segment = segments.find((s) => s.id === segmentId);
  const group = segment && audience(segment.rule, campaign?.ownerId ?? me.userId);
  const people = group?.[channel];
  const sms = `${form.values.body.trim()} ${t("campaign.smsEnding", { business: tenant.name })}`;
  const parts = smsParts(sms);

  const save = (
    { segmentId, sendAt, ...values }: typeof form.values,
    status: "DRAFT" | "SCHEDULED" | "PAUSED",
  ) => {
    if (!segmentId) return;
    saveCampaign(campaign?.id, {
      ...values,
      subject: values.channel === "EMAIL" ? values.subject : undefined,
      segmentId,
      sendAt: sendAt ? time.fromPicker(sendAt) : undefined,
      status,
    });
    toast.success(
      t(
        running
          ? status === "DRAFT"
            ? "campaign.movedToDraft"
            : "campaign.saved"
          : status === "DRAFT"
            ? "campaign.draftSaved"
            : "campaign.scheduled",
      ),
    );
    navigate("/campaigns");
  };
  // Editing keeps a paused campaign paused.
  const submit = form.onSubmit((values) =>
    save(values, campaign?.status === "PAUSED" ? "PAUSED" : "SCHEDULED"),
  );
  // A draft needs only a name and a segment.
  const saveDraft = () => {
    form.clearErrors();
    const wrong = (["name", "segmentId"] as const).filter(
      (field) => form.validateField(field).hasError,
    );
    if (wrong.length === 0) save(form.values, "DRAFT");
  };

  return (
    <>
      <form noValidate onSubmit={(e) => e.preventDefault()}>
        {sent && <Alert className="notice" icon={<Info />} title={t("campaign.sentBanner")} />}
        <div className="detail-grid">
          <div className="stack">
            <Panel title={t("campaign.details")}>
              <div className="fields">
                <TextInput
                  label={t("campaign.name")}
                  required
                  maxLength={200}
                  {...form.getInputProps("name")}
                />
                <Input.Wrapper label={t("campaign.channel")} labelElement="div">
                  <div>
                    <SegmentedControl
                      aria-label={t("campaign.channel")}
                      data={CHANNELS.map((value) => ({ value, label: t(`campaign.${value}`) }))}
                      {...form.getInputProps("channel")}
                    />
                  </div>
                </Input.Wrapper>
                <Select
                  label={t("campaign.segment")}
                  required
                  data={segments.map((s) => ({
                    value: s.id,
                    label: `${s.name} (${ruleText(s.rule)})`,
                  }))}
                  {...form.getInputProps("segmentId")}
                />
                <div>
                  <Button
                    size="xs"
                    variant="light"
                    disabled={sent}
                    leftSection={<Plus size={14} />}
                    onClick={() => setAddingSegment(true)}
                  >
                    {t("campaign.newSegment")}
                  </Button>
                </div>
              </div>
            </Panel>
            <Panel title={t("campaign.body")}>
              <div className="fields">
                {channel === "EMAIL" && (
                  <TextInput
                    label={t("campaign.subject")}
                    required
                    maxLength={150}
                    {...form.getInputProps("subject")}
                  />
                )}
                <Textarea
                  label={t("campaign.body")}
                  required
                  rows={channel === "EMAIL" ? 8 : 4}
                  {...form.getInputProps("body")}
                />
                <Text size="sm" c="dimmed">
                  {t(channel === "EMAIL" ? "campaign.footer" : "campaign.smsHint")}
                </Text>
                {channel === "SMS" && (
                  <Input.Wrapper
                    label={t("campaign.preview")}
                    labelElement="div"
                    description={t("campaign.smsLength", { n: sms.length, count: parts })}
                    inputWrapperOrder={["label", "input", "description"]}
                  >
                    <div className="sms-preview">{sms}</div>
                  </Input.Wrapper>
                )}
              </div>
            </Panel>
            <Panel title={t("campaign.schedule")}>
              <div className="fields">
                <Input.Wrapper label={t("campaign.repeat")} labelElement="div">
                  <div>
                    <SegmentedControl
                      aria-label={t("campaign.repeat")}
                      data={REPEATS.map((value) => ({ value, label: t(`campaign.${value}`) }))}
                      {...form.getInputProps("repeat")}
                    />
                  </div>
                </Input.Wrapper>
                <DateTimeField
                  label={t("campaign.sendAt")}
                  required
                  maw={280}
                  {...form.getInputProps("sendAt")}
                />
              </div>
            </Panel>
          </div>
          <aside className="form-summary">
            <Panel title={t("campaign.audience")}>
              <div className="fields">
                {sent ? (
                  <Text size="sm">
                    {t("campaign.sentCount", { count: campaign.sentCount ?? 0 })}
                  </Text>
                ) : group && people ? (
                  <List size="sm" spacing={6} listStyleType="none">
                    <List.Item>{t("campaign.matched", { count: group.matched })}</List.Item>
                    {people.unsubscribed > 0 && (
                      <List.Item>
                        {t("campaign.unsubscribed", { n: people.unsubscribed })}
                      </List.Item>
                    )}
                    {people.noConsent > 0 && (
                      <List.Item>{t("campaign.noConsent", { n: people.noConsent })}</List.Item>
                    )}
                    {people.unreachable > 0 && (
                      <List.Item>
                        {t(`campaign.unreachable_${channel}`, { n: people.unreachable })}
                      </List.Item>
                    )}
                    <List.Item fw={700}>
                      {t("campaign.receiving", { count: people.receiving })}
                    </List.Item>
                    {channel === "SMS" && parts > 1 && (
                      <List.Item>
                        {t("campaign.smsTotal", { n: people.receiving * parts })}
                      </List.Item>
                    )}
                    <List.Item c="dimmed">
                      {t(repeat === "ONCE" ? "campaign.calculatedOnce" : "campaign.recalculated")}
                    </List.Item>
                  </List>
                ) : (
                  <Text size="sm" c="dimmed">
                    {t("campaign.chooseSegment")}
                  </Text>
                )}
                {!sent && people?.receiving === 0 && (
                  <Alert color="yellow" icon={<TriangleAlert />} title={t("campaign.nobody")} />
                )}
                {!sent && (
                  <>
                    {/* Not a submit button: Enter in a field must not trigger this. */}
                    <Button fullWidth onClick={() => submit()}>
                      {t(running ? "campaign.saveChanges" : "campaign.schedule")}
                    </Button>
                    <Button fullWidth variant="default" onClick={saveDraft}>
                      {t(running ? "campaign.backToDraft" : "campaign.saveDraft")}
                    </Button>
                  </>
                )}
              </div>
            </Panel>
          </aside>
        </div>
      </form>
      {addingSegment && (
        <SegmentModal
          ownerId={campaign?.ownerId}
          onClose={() => setAddingSegment(false)}
          onCreated={(id) => form.setFieldValue("segmentId", id)}
        />
      )}
    </>
  );
}
