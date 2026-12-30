import { ArrowLeftRight, FileText } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import type { LeadResponse } from "../api/generated/model";
import { QuoteBuilderModal } from "../quotes/QuoteBuilderModal";
import { RailButton, RecordActionRail } from "../work/RecordActionRail";
import { HandOverLeadModal } from "./LeadModals";

/** What can be done for a lead beside its page: the common actions, and a quote and a hand-over while it is open. */
export function LeadActionRail({ lead, closed }: { lead: LeadResponse; closed: boolean }) {
  const { t } = useTranslation();
  const role = useGetSession().data?.currentTenant?.role;
  const mayHandOver = role !== undefined && (role.admin || role.handOverScope !== "NONE");
  const [dialog, setDialog] = useState<"quote" | "handOver">();
  const close = () => {
    setDialog(undefined);
  };

  return (
    <RecordActionRail subject={{ leadId: lead.id }} name={lead.name} label={t("rail.leadTitle")}>
      {!closed && (
        <RailButton
          icon={FileText}
          label={t("rail.quote")}
          onClick={() => {
            setDialog("quote");
          }}
        />
      )}
      {!closed && mayHandOver && (
        <RailButton
          icon={ArrowLeftRight}
          label={t("rail.handOver")}
          onClick={() => {
            setDialog("handOver");
          }}
        />
      )}
      {dialog === "quote" && <QuoteBuilderModal lead={lead} onClose={close} />}
      {dialog === "handOver" && <HandOverLeadModal lead={lead} onClose={close} />}
    </RecordActionRail>
  );
}
