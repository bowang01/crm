import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import {
  getListAttachmentsQueryKey,
  uploadAttachment,
} from "../api/generated/endpoints/attachment-controller/attachment-controller";
import { ApiError, apiErrorKey } from "../api/http";
import type { WorkSubject } from "./workCache";

/** The server refuses bigger files (docs/adr/0005-file-storage.md); checking here saves the upload. */
const MAX_BYTES = 20 * 1024 * 1024;

/** Uploads files to a record: one request per file, so one refused file does not stop the others. */
export function useUploadFiles(subject: WorkSubject) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [uploading, setUploading] = useState(false);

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
      await queryClient.invalidateQueries({ queryKey: getListAttachmentsQueryKey() });
    }
  };

  return { upload, uploading };
}
