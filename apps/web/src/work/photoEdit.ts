import type { AttachmentResponse } from "../api/generated/model";

/** A quarter turn clockwise: 0, 90, 180 or 270. */
export type Rotation = 0 | 90 | 180 | 270;

/** A part of the (turned) photo, each value a share of its width or height between 0 and 1. */
export interface CropRect {
  x: number;
  y: number;
  width: number;
  height: number;
}

/** What the viewer shows: pictures the browser can draw (not HEIC) and PDFs; other files are downloaded. */
export function previewKind(file: AttachmentResponse): "image" | "pdf" | null {
  if (file.contentType === "application/pdf") return "pdf";
  if (["image/jpeg", "image/png", "image/gif", "image/webp"].includes(file.contentType)) {
    return "image";
  }
  return null;
}

/** The server replaces only the photos it decodes (JPG, PNG, GIF), for whoever may delete them; a PDF has a thumbnail too. */
export function mayEditPhoto(file: AttachmentResponse): boolean {
  return ["image/jpeg", "image/png", "image/gif"].includes(file.contentType) && file.canDelete;
}

export function turn(rotation: Rotation, direction: "left" | "right"): Rotation {
  return ((rotation + (direction === "right" ? 90 : 270)) % 360) as Rotation;
}

/** The size of the photo after turning it. */
export function rotatedSize(
  width: number,
  height: number,
  rotation: Rotation,
): { width: number; height: number } {
  return rotation % 180 === 0 ? { width, height } : { width: height, height: width };
}

const clamp = (value: number) => Math.min(1, Math.max(0, value));

/** The rectangle between two dragged points (shares of the shown photo); null when it is too small to mean a crop. */
export function cropBetween(
  start: { x: number; y: number },
  end: { x: number; y: number },
): CropRect | null {
  const x1 = clamp(Math.min(start.x, end.x));
  const y1 = clamp(Math.min(start.y, end.y));
  const x2 = clamp(Math.max(start.x, end.x));
  const y2 = clamp(Math.max(start.y, end.y));
  return x2 - x1 < 0.02 || y2 - y1 < 0.02
    ? null
    : { x: x1, y: y1, width: x2 - x1, height: y2 - y1 };
}

/** The crop in whole pixels of the turned photo, at least one pixel; the whole photo without a crop. */
export function cropPixels(
  crop: CropRect | null,
  width: number,
  height: number,
): { x: number; y: number; width: number; height: number } {
  if (crop === null) return { x: 0, y: 0, width, height };
  const x = Math.min(width - 1, Math.round(crop.x * width));
  const y = Math.min(height - 1, Math.round(crop.y * height));
  return {
    x,
    y,
    width: Math.max(1, Math.min(width - x, Math.round(crop.width * width))),
    height: Math.max(1, Math.min(height - y, Math.round(crop.height * height))),
  };
}

/**
 * The type and name the edited photo is saved as: JPG and PNG keep theirs; a GIF becomes a PNG, because a
 * browser cannot write GIFs.
 */
export function editedFile(
  fileName: string,
  contentType: string,
): { fileName: string; contentType: "image/jpeg" | "image/png" } {
  if (contentType === "image/jpeg") return { fileName, contentType };
  if (contentType === "image/png") return { fileName, contentType };
  const dot = fileName.lastIndexOf(".");
  return {
    fileName: `${dot > 0 ? fileName.slice(0, dot) : fileName}.png`,
    contentType: "image/png",
  };
}
