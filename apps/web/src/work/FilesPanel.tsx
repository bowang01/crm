import {
  ActionIcon,
  Alert,
  Button,
  Card,
  Center,
  FileButton,
  Group,
  Image,
  Loader,
  Stack,
  Text,
  Title,
} from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { Download, Eye, FileText, Trash2, Upload } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  getDownloadAttachmentUrl,
  getListAttachmentsQueryKey,
  getShowThumbnailUrl,
  useDeleteAttachment,
  useListAttachments,
} from "../api/generated/endpoints/attachment-controller/attachment-controller";
import type { AttachmentResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { useFormatDate } from "../shared/format";
import { useIsDemo } from "../shared/permissions/useMay";
import { FileViewerModal } from "./FileViewerModal";
import { PhotoEditorModal } from "./PhotoEditorModal";
import { previewKind } from "./photoEdit";
import { useUploadFiles } from "./useUploadFiles";
import type { WorkSubject } from "./workCache";

/** The small preview in front of every file: a photo's or a PDF's thumbnail, or a file icon. */
const PREVIEW_SIZE = 48;

/** 1 MB = 1000 kB, as the file managers of the people who use this show it. */
function fileSize(bytes: number): string {
  return bytes < 1_000_000
    ? `${String(Math.max(1, Math.round(bytes / 1000)))} kB`
    : `${(bytes / 1_000_000).toFixed(1)} MB`;
}

/**
 * The files and photos of a customer, lead or project: upload by button (not when readOnly: the page has it
 * elsewhere) or by dropping them on the card.
 */
export function FilesPanel({
  subject,
  readOnly = false,
}: {
  subject: WorkSubject;
  readOnly?: boolean;
}) {
  const { t } = useTranslation();
  // The demo business takes no uploads (docs/adr/0024)
  const demo = useIsDemo();
  const queryClient = useQueryClient();
  const formatDate = useFormatDate();
  const files = useListAttachments({ ...subject, pageSize: 100 });
  const { upload, uploading } = useUploadFiles(subject);
  const [viewing, setViewing] = useState<AttachmentResponse | null>(null);
  const [editing, setEditing] = useState<AttachmentResponse | null>(null);
  const refresh = () => queryClient.invalidateQueries({ queryKey: getListAttachmentsQueryKey() });
  const remove = useDeleteAttachment({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("file.deleted") });
        void refresh();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });

  const items = files.data?.items ?? [];

  const confirmDelete = (file: AttachmentResponse) => {
    modals.openConfirmModal({
      title: t("file.deleteTitle", { name: file.fileName }),
      centered: true,
      children: <Text size="sm">{t("common.deleteText")}</Text>,
      labels: { confirm: t("common.delete"), cancel: t("common.cancel") },
      confirmProps: { color: "red" },
      onConfirm: () => {
        remove.mutate({ id: file.id });
      },
    });
  };

  const deleteButton = (file: AttachmentResponse) =>
    file.canDelete && (
      <ActionIcon
        variant="subtle"
        color="gray"
        aria-label={`${t("common.delete")}: ${file.fileName}`}
        onClick={() => {
          confirmDelete(file);
        }}
      >
        <Trash2 size={16} />
      </ActionIcon>
    );

  return (
    <Card
      withBorder
      radius="md"
      padding="lg"
      onDragOver={(event) => {
        event.preventDefault();
      }}
      onDrop={(event) => {
        event.preventDefault();
        if (!demo) void upload([...event.dataTransfer.files]);
      }}
    >
      <Group justify="space-between" mb="md">
        <Title order={4}>{t("file.title")}</Title>
        {!readOnly && !demo && (
          <FileButton
            multiple
            onChange={(chosen) => {
              void upload(chosen);
            }}
          >
            {(button) => (
              <Button
                size="xs"
                variant="light"
                loading={uploading}
                leftSection={<Upload size={14} />}
                {...button}
              >
                {t("file.upload")}
              </Button>
            )}
          </FileButton>
        )}
      </Group>
      <Text size="xs" c="dimmed" mb="sm">
        {demo ? t("demo.uploadsOff") : t("file.hint")}
      </Text>
      {files.isPending && <Loader size="xs" aria-label={t("common.loading")} />}
      {files.isError && (
        <Alert color="red">
          <Group justify="space-between">
            {t(apiErrorKey(files.error))}
            <Button
              size="xs"
              variant="default"
              onClick={() => {
                void files.refetch();
              }}
            >
              {t("common.retry")}
            </Button>
          </Group>
        </Alert>
      )}
      {files.isSuccess && items.length === 0 && (
        <Text size="sm" c="dimmed">
          {t("file.empty")}
        </Text>
      )}
      {files.isSuccess && files.data.total > items.length && (
        <Text size="xs" c="dimmed" mb="xs">
          {t("common.moreRows", { shown: items.length, total: files.data.total })}
        </Text>
      )}
      <Stack gap="sm">
        {items.map((file) => (
          <Group key={file.id} gap="sm" wrap="nowrap">
            {file.hasThumbnail ? (
              <Image
                src={getShowThumbnailUrl(file.id)}
                alt={file.fileName}
                w={PREVIEW_SIZE}
                h={PREVIEW_SIZE}
                radius="sm"
                fit="cover"
                style={{
                  flex: "none",
                  cursor: previewKind(file) === null ? undefined : "zoom-in",
                }}
                onClick={() => {
                  if (previewKind(file) !== null) setViewing(file);
                }}
              />
            ) : (
              <Center
                w={PREVIEW_SIZE}
                h={PREVIEW_SIZE}
                bg="var(--mantine-color-gray-1)"
                style={{ flex: "none", borderRadius: "var(--mantine-radius-sm)" }}
              >
                <FileText size={22} color="var(--mantine-color-gray-6)" />
              </Center>
            )}
            <div style={{ flex: 1, minWidth: 0 }}>
              <Text size="sm" fw={500} truncate title={file.fileName}>
                {file.fileName}
              </Text>
              <Text size="xs" c="dimmed">
                {[fileSize(file.sizeBytes), file.uploadedBy?.name, formatDate(file.createdAt)]
                  .filter((part) => part !== undefined)
                  .join(", ")}
              </Text>
            </div>
            {previewKind(file) !== null && (
              <Button
                size="compact-sm"
                variant="subtle"
                leftSection={<Eye size={14} />}
                aria-label={`${t("file.view")}: ${file.fileName}`}
                onClick={() => {
                  setViewing(file);
                }}
              >
                {t("file.view")}
              </Button>
            )}
            <Button
              component="a"
              href={getDownloadAttachmentUrl(file.id)}
              download
              size="compact-sm"
              variant="subtle"
              leftSection={<Download size={14} />}
              aria-label={`${t("file.download")}: ${file.fileName}`}
            >
              {t("file.download")}
            </Button>
            {deleteButton(file)}
          </Group>
        ))}
      </Stack>
      {viewing !== null && (
        <FileViewerModal
          file={viewing}
          sizeLabel={fileSize(viewing.sizeBytes)}
          onClose={() => {
            setViewing(null);
          }}
          onEdit={() => {
            setEditing(viewing);
            setViewing(null);
          }}
        />
      )}
      {editing !== null && (
        <PhotoEditorModal
          file={editing}
          onClose={() => {
            setEditing(null);
          }}
          onSaved={() => {
            setEditing(null);
          }}
        />
      )}
    </Card>
  );
}
