import { ArrowLeftRight, ReceiptText } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Permission, type ProjectResponse } from "../api/generated/model";
import { CreateInvoiceModal } from "../invoices/CreateInvoiceModal";
import { useMay, useMayHandOver } from "../shared/permissions/useMay";
import { RailButton, RecordActionRail } from "../work/RecordActionRail";
import { HandOverProjectModal } from "./HandOverProjectModal";

/** What can be done for a project beside its page: the common actions, an invoice and a hand-over. Quotes are made on the lead. */
export function ProjectActionRail({ project }: { project: ProjectResponse }) {
  const { t } = useTranslation();
  const mayHandOver = useMayHandOver();
  const mayInvoice = useMay()(Permission.CREATE_INVOICES);
  const [dialog, setDialog] = useState<"invoice" | "handOver">();
  const close = () => {
    setDialog(undefined);
  };

  return (
    <RecordActionRail
      subject={{ projectId: project.id }}
      name={project.name}
      label={t("rail.title")}
    >
      {mayInvoice && (
        <RailButton
          icon={ReceiptText}
          label={t("rail.invoice")}
          onClick={() => {
            setDialog("invoice");
          }}
        />
      )}
      {mayHandOver && (
        <RailButton
          icon={ArrowLeftRight}
          label={t("rail.handOver")}
          onClick={() => {
            setDialog("handOver");
          }}
        />
      )}
      {dialog === "invoice" && <CreateInvoiceModal project={project} onClose={close} />}
      {dialog === "handOver" && <HandOverProjectModal project={project} onClose={close} />}
    </RecordActionRail>
  );
}
