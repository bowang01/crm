import {
  ActionIcon,
  Alert,
  Anchor,
  Button,
  Card,
  FileButton,
  Group,
  Image,
  Loader,
  SimpleGrid,
  Stack,
  Text,
  Title,
} from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { Download, FileText, Trash2, Upload } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  getDownloadAttachmentUrl,
  getListAttachmentsQueryKey,
  getShowThumbnailUrl,
  uploadAttachment,
  useDeleteAttachment,
  useListAttachments,
} from "../api/generated/endpoints/attachment-controller/attachment-controller";
import type { AttachmentResponse } from "../api/generated/model";
import { ApiError, apiErrorKey } from "../api/http";
import { useFormatDate } from "../shared/format";
import type { WorkSubject } from "./workCache";

/** The server refuses bigger files (docs/adr/0005-file-storage.md); checking here saves the upload. */
const MAX_BYTES = 20 * 1024 * 1024;

/** 1 MB = 1000 kB, as the file managers of the people who use this show it. */
function fileSize(bytes: number): string {
  return bytes < 1_000_000
    ? `${String(Math.max(1, Math.round(bytes / 1000)))} kB`
    : `${(bytes / 1_000_000).toFixed(1)} MB`;
}

/** The files and photos of a customer, lead or project: upload by button or by dropping them on the card. */
export function FilesPanel({ subject }: { subject: WorkSubject }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatDate = useFormatDate();
  const files = useListAttachments({ ...subject, pageSize: 100 });
  const [uploading, setUploading] = useState(false);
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

  /** One request per file, so one refused file does not stop the others. */
  const upload = async (chosen: File[]) => {
    if (chosen.length === 0) return;
    setUploading(true);
    let uploaded = 0;
    for (const file of chosen) {
      if (file.size > MAX_BYTES) {
        notifications.show({
          color: "red",
          message: `${file.name}: ${t("errors.FILE_TOO_LARGE")}`,
        });
        continue;
      }
      try {
        await uploadAttachment({ file }, subject);
        uploaded += 1;
      } catch (error) {
        const message = error instanceof ApiError ? t(apiErrorKey(error)) : t("errors.UNKNOWN");
        notifications.show({ color: "red", message: `${file.name}: ${message}` });
      }
    }
    setUploading(false);
    if (uploaded > 0) {
      notifications.show({ color: "green", message: t("file.uploaded", { count: uploaded }) });
      await refresh();
    }
  };

  const items = files.data?.items ?? [];
  const photos = items.filter((file) => file.hasThumbnail);
  const others = items.filter((file) => !file.hasThumbnail);

  const confirmDelete = (file: AttachmentResponse) => {
    modals.openConfirmModal({
      title: t("file.deleteTitle", { name: file.fileName }),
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
        void upload([...event.dataTransfer.files]);
      }}
    >
      <Group justify="space-between" mb="md">
        <Title order={4}>{t("file.title")}</Title>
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
      </Group>
      <Text size="xs" c="dimmed" mb="sm">
        {t("file.hint")}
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
        {photos.length > 0 && (
          <SimpleGrid cols={{ base: 2, sm: 3, md: 4 }} spacing="xs">
            {photos.map((file) => (
              <div key={file.id}>
                <Image
                  src={getShowThumbnailUrl(file.id)}
                  alt={file.fileName}
                  h={96}
                  radius="md"
                  style={{ cursor: "zoom-in" }}
                  onClick={() => {
                    modals.open({
                      title: file.fileName,
                      size: "lg",
                      children: (
                        <Stack gap="sm">
                          <Image
                            src={getShowThumbnailUrl(file.id)}
                            alt={file.fileName}
                            radius="md"
                          />
                          <Anchor href={getDownloadAttachmentUrl(file.id)} size="sm" download>
                            {t("file.downloadOriginal", { size: fileSize(file.sizeBytes) })}
                          </Anchor>
                        </Stack>
                      ),
                    });
                  }}
                />
                <Group justify="space-between" wrap="nowrap" gap={4}>
                  <Text size="xs" truncate title={file.fileName}>
                    {file.fileName}
                  </Text>
                  {deleteButton(file)}
                </Group>
              </div>
            ))}
          </SimpleGrid>
        )}
        {others.map((file) => (
          <Group key={file.id} gap="sm" wrap="nowrap">
            <FileText size={20} />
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
    </Card>
  );
}
