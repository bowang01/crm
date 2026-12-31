import { Alert, Box, Button, Group, Loader, Modal, Stack, Text } from "@mantine/core";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { RotateCcw, RotateCw, Undo2 } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import {
  getDownloadAttachmentUrl,
  getListAttachmentsQueryKey,
  useReplaceAttachment,
} from "../api/generated/endpoints/attachment-controller/attachment-controller";
import type { AttachmentResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import {
  cropBetween,
  cropPixels,
  editedFile,
  rotatedSize,
  turn,
  type CropRect,
  type Rotation,
} from "./photoEdit";

const PREVIEW_WIDTH = 720;
const PREVIEW_HEIGHT = 480;

/** Draws the turned and cropped photo at the given scale (1: full size, to save). */
function draw(
  image: HTMLImageElement,
  rotation: Rotation,
  crop: CropRect | null,
  scale: number,
  canvas: HTMLCanvasElement,
) {
  const turned = rotatedSize(image.naturalWidth, image.naturalHeight, rotation);
  const part = cropPixels(crop, turned.width, turned.height);
  canvas.width = Math.max(1, Math.round(part.width * scale));
  canvas.height = Math.max(1, Math.round(part.height * scale));
  const context = canvas.getContext("2d");
  if (context === null) return;
  context.scale(scale, scale);
  context.translate(-part.x, -part.y);
  context.translate(turned.width / 2, turned.height / 2);
  context.rotate((rotation * Math.PI) / 180);
  context.drawImage(image, -image.naturalWidth / 2, -image.naturalHeight / 2);
}

/**
 * Turns and crops a photo in the browser and saves it in place of the original (POST /attachments/{id}/replace):
 * drag over the photo to choose the part to keep.
 */
export function PhotoEditorModal({
  file,
  onClose,
  onSaved,
}: {
  file: AttachmentResponse;
  onClose: () => void;
  onSaved: () => void;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const [image, setImage] = useState<HTMLImageElement | null>(null);
  const [failed, setFailed] = useState(false);
  const [rotation, setRotation] = useState<Rotation>(0);
  const [crop, setCrop] = useState<CropRect | null>(null);
  const [drag, setDrag] = useState<{
    start: { x: number; y: number };
    end: { x: number; y: number };
  } | null>(null);
  const replace = useReplaceAttachment({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("file.photoSaved") });
        void queryClient.invalidateQueries({ queryKey: getListAttachmentsQueryKey() });
        onSaved();
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });

  useEffect(() => {
    const loading = new Image();
    loading.onload = () => {
      setImage(loading);
    };
    loading.onerror = () => {
      setFailed(true);
    };
    loading.src = getDownloadAttachmentUrl(file.id);
  }, [file.id]);

  // The preview shows the whole turned photo; the crop is drawn over it
  useEffect(() => {
    const canvas = canvasRef.current;
    if (image === null || canvas === null) return;
    const turned = rotatedSize(image.naturalWidth, image.naturalHeight, rotation);
    const scale = Math.min(1, PREVIEW_WIDTH / turned.width, PREVIEW_HEIGHT / turned.height);
    draw(image, rotation, null, scale, canvas);
  }, [image, rotation]);

  const point = (event: React.PointerEvent<HTMLElement>) => {
    const box = event.currentTarget.getBoundingClientRect();
    return { x: (event.clientX - box.left) / box.width, y: (event.clientY - box.top) / box.height };
  };

  const shown = drag === null ? crop : cropBetween(drag.start, drag.end);

  const save = () => {
    if (image === null) return;
    const target = editedFile(file.fileName, file.contentType);
    const canvas = document.createElement("canvas");
    draw(image, rotation, crop, 1, canvas);
    canvas.toBlob(
      (blob) => {
        if (blob === null) {
          notifications.show({ color: "red", message: t("errors.UNKNOWN") });
          return;
        }
        replace.mutate({
          id: file.id,
          params: { version: file.version },
          data: { file: new File([blob], target.fileName, { type: target.contentType }) },
        });
      },
      target.contentType,
      0.92,
    );
  };

  return (
    <Modal
      opened
      onClose={onClose}
      centered
      size="auto"
      title={t("file.editTitle", { name: file.fileName })}
    >
      <Stack gap="sm">
        {failed && <Alert color="red">{t("file.showFailed")}</Alert>}
        {!failed && image === null && <Loader size="sm" aria-label={t("common.loading")} />}
        {image !== null && (
          <>
            <Group gap="xs">
              <Button
                size="xs"
                variant="default"
                leftSection={<RotateCcw size={14} />}
                onClick={() => {
                  setRotation(turn(rotation, "left"));
                  setCrop(null);
                }}
              >
                {t("file.rotateLeft")}
              </Button>
              <Button
                size="xs"
                variant="default"
                leftSection={<RotateCw size={14} />}
                onClick={() => {
                  setRotation(turn(rotation, "right"));
                  setCrop(null);
                }}
              >
                {t("file.rotateRight")}
              </Button>
              <Button
                size="xs"
                variant="subtle"
                leftSection={<Undo2 size={14} />}
                disabled={crop === null}
                onClick={() => {
                  setCrop(null);
                }}
              >
                {t("file.undoCrop")}
              </Button>
            </Group>
            <Text size="xs" c="dimmed">
              {t("file.cropHint")}
            </Text>
            <Box
              pos="relative"
              style={{
                alignSelf: "center",
                cursor: "crosshair",
                touchAction: "none",
                lineHeight: 0,
              }}
              onPointerDown={(event) => {
                event.currentTarget.setPointerCapture(event.pointerId);
                const at = point(event);
                setDrag({ start: at, end: at });
              }}
              onPointerMove={(event) => {
                if (drag !== null) setDrag({ ...drag, end: point(event) });
              }}
              onPointerUp={(event) => {
                if (drag !== null) {
                  const chosen = cropBetween(drag.start, point(event));
                  if (chosen !== null) setCrop(chosen);
                }
                setDrag(null);
              }}
            >
              <canvas ref={canvasRef} aria-label={file.fileName} role="img" />
              {shown !== null && (
                <div
                  style={{
                    position: "absolute",
                    left: `${String(shown.x * 100)}%`,
                    top: `${String(shown.y * 100)}%`,
                    width: `${String(shown.width * 100)}%`,
                    height: `${String(shown.height * 100)}%`,
                    border: "2px solid white",
                    boxShadow: "0 0 0 9999px rgba(0, 0, 0, 0.45)",
                    pointerEvents: "none",
                  }}
                />
              )}
            </Box>
            {file.contentType === "image/gif" && (
              <Text size="xs" c="dimmed">
                {t("file.gifAsPng")}
              </Text>
            )}
          </>
        )}
        <Group justify="flex-end">
          <Button variant="default" onClick={onClose}>
            {t("common.cancel")}
          </Button>
          <Button
            onClick={save}
            loading={replace.isPending}
            disabled={image === null || (rotation === 0 && crop === null)}
          >
            {t("common.save")}
          </Button>
        </Group>
      </Stack>
    </Modal>
  );
}
