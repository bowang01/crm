import { Alert, Button, Group, Image, Loader, Modal, Stack } from "@mantine/core";
import { Download, Pencil } from "lucide-react";
import { useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { getDownloadAttachmentUrl } from "../api/generated/endpoints/attachment-controller/attachment-controller";
import type { AttachmentResponse } from "../api/generated/model";
import { mayEditPhoto, previewKind } from "./photoEdit";

/**
 * A PDF is fetched and shown from a blob: URL, because the API forbids framing its own answers and sends files
 * as downloads (docs/adr/0005-file-storage.md); the browser's PDF viewer shows the blob.
 */
function PdfFrame({ file }: { file: AttachmentResponse }) {
  const { t } = useTranslation();
  const [url, setUrl] = useState<string | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let objectUrl: string | null = null;
    let cancelled = false;
    fetch(getDownloadAttachmentUrl(file.id), { credentials: "same-origin" })
      .then((response) => (response.ok ? response.blob() : Promise.reject(new Error("not ok"))))
      .then((blob) => {
        if (cancelled) return;
        objectUrl = URL.createObjectURL(new Blob([blob], { type: "application/pdf" }));
        setUrl(objectUrl);
      })
      .catch(() => {
        if (!cancelled) setFailed(true);
      });
    return () => {
      cancelled = true;
      if (objectUrl !== null) URL.revokeObjectURL(objectUrl);
    };
  }, [file.id]);

  if (failed) return <Alert color="red">{t("file.showFailed")}</Alert>;
  if (url === null) return <Loader size="sm" aria-label={t("common.loading")} />;
  return (
    <iframe
      src={url}
      title={file.fileName}
      style={{ width: "100%", height: "75vh", border: 0, borderRadius: 8 }}
    />
  );
}

/** Shows a picture or a PDF in the middle of the screen, with the download and, for photos, the editor. */
export function FileViewerModal({
  file,
  onClose,
  onEdit,
  sizeLabel,
}: {
  file: AttachmentResponse;
  onClose: () => void;
  onEdit: () => void;
  sizeLabel: string;
}) {
  const { t } = useTranslation();
  const kind = previewKind(file);

  return (
    <Modal
      opened
      onClose={onClose}
      centered
      size={kind === "pdf" ? "80%" : "xl"}
      title={file.fileName}
    >
      <Stack gap="sm">
        {kind === "image" && (
          <Image
            src={getDownloadAttachmentUrl(file.id)}
            alt={file.fileName}
            radius="md"
            fit="contain"
            mah="70vh"
          />
        )}
        {kind === "pdf" && <PdfFrame file={file} />}
        <Group justify="flex-end" gap="xs">
          {mayEditPhoto(file) && (
            <Button variant="light" leftSection={<Pencil size={14} />} onClick={onEdit}>
              {t("file.edit")}
            </Button>
          )}
          <Button
            component="a"
            href={getDownloadAttachmentUrl(file.id)}
            download
            variant="default"
            leftSection={<Download size={14} />}
          >
            {t("file.downloadOriginal", { size: sizeLabel })}
          </Button>
        </Group>
      </Stack>
    </Modal>
  );
}
