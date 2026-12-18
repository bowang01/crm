import { Button, List, NumberInput, TextInput } from "@mantine/core";
import { useForm } from "@mantine/form";
import { Check } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Navigate, useNavigate, useParams } from "react-router";
import { DateField, useRules } from "../forms";
import { formatMoney, withGst } from "../format";
import { isClosedStage, type Lead } from "../model";
import { userName, useStore } from "../store";
import { toast } from "../toast";
import { ContactLines, NotFound, PageBody, PageHeader, Panel, Person, PrivacyAlert } from "../ui";

/** Winning a lead creates the project and makes the account active. */
export function WinLead() {
  const { t } = useTranslation();
  const { id = "" } = useParams();
  const { leads } = useStore();
  const lead = leads.find((l) => l.id === id);
  // Checked only when the page opens: winning closes the lead, and then the form itself moves on.
  const [wasClosed] = useState(() => lead !== undefined && isClosedStage(lead.stage));
  if (!lead) return <NotFound back={{ to: "/leads", label: t("lead.title") }} />;
  if (wasClosed) return <Navigate to={`/leads/${id}`} replace />;
  return (
    <>
      <PageHeader
        back={{ to: `/leads/${id}`, label: lead.projectName }}
        title={t("win.title", { name: lead.projectName })}
      />
      <PageBody>
        <WinForm lead={lead} />
      </PageBody>
    </>
  );
}

function WinForm({ lead }: { lead: Lead }) {
  const { t } = useTranslation();
  const { companyOf, winLead, projectStages } = useStore();
  const navigate = useNavigate();
  const rules = useRules();
  const form = useForm({
    initialValues: {
      amount: (lead.amount ?? "") as number | string,
      projectName: lead.projectName,
      dueDate: lead.targetDate ?? null,
    },
    validate: { projectName: rules.required, amount: rules.required },
  });
  const v = form.values;

  const summary = [
    t("win.sumProject", {
      name: v.projectName || t("win.noName"),
      status: projectStages[0]?.name ?? "",
    }),
    t("win.sumCustomer", { name: lead.name }),
    t("win.sumOwner", { name: userName(lead.ownerId) }),
    t("win.sumHistory"),
    ...(lead.privacyNotice === "PENDING" ? [t("win.sumNotice")] : []),
    t("win.sumFinal"),
  ];

  const submit = form.onSubmit((values) => {
    const projectId = winLead(lead.id, {
      amount: Number(values.amount),
      project: { name: values.projectName, dueDate: values.dueDate ?? undefined },
    });
    toast.success(t("win.done"));
    navigate(`/projects/${projectId}`, { replace: true });
  });

  return (
    <form noValidate onSubmit={(e) => e.preventDefault()}>
      <div className="detail-grid">
        <div className="stack">
          {lead.privacyNotice === "PENDING" && (
            <PrivacyAlert kind="leads" id={lead.id} name={lead.name} />
          )}
          <Panel title={t("project.one")}>
            <div className="fields">
              <TextInput
                label={t("project.name")}
                required
                maxLength={200}
                {...form.getInputProps("projectName")}
              />
              <div className="two-columns">
                <NumberInput
                  label={t("win.amount")}
                  description={
                    v.amount
                      ? t("lead.inclGstValue", { amount: formatMoney(withGst(Number(v.amount))) })
                      : " "
                  }
                  inputWrapperOrder={["label", "input", "description", "error"]}
                  required
                  prefix="$"
                  thousandSeparator=","
                  min={0}
                  decimalScale={2}
                  hideControls
                  {...form.getInputProps("amount")}
                />
                <DateField label={t("project.due")} {...form.getInputProps("dueDate")} />
              </div>
            </div>
          </Panel>
          <Panel title={t("customers.one")}>
            <Person
              name={lead.name}
              sub={[lead.title, companyOf(lead)].filter(Boolean).join(", ")}
              size={44}
            />
            <ContactLines phone={lead.phone} email={lead.email} />
          </Panel>
        </div>

        <aside className="form-summary">
          <Panel title={t("win.summary")}>
            <List size="sm" spacing="xs" icon={<Check size={14} />}>
              {summary.map((line) => (
                <List.Item key={line}>{line}</List.Item>
              ))}
            </List>
            {/* Not a submit button: Enter in a field must not trigger this. */}
            <Button fullWidth mt="lg" onClick={() => submit()}>
              {t("win.submit")}
            </Button>
          </Panel>
        </aside>
      </div>
    </form>
  );
}
