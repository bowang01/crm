import { describe, expect, it } from "vitest";
import type { AttachmentResponse } from "../api/generated/model";
import {
  cropBetween,
  cropPixels,
  editedFile,
  mayEditPhoto,
  previewKind,
  rotatedSize,
  turn,
} from "./photoEdit";

const file = (contentType: string, hasThumbnail: boolean, canDelete = true) =>
  ({ contentType, hasThumbnail, canDelete }) as AttachmentResponse;

describe("photo editing", () => {
  it("views pictures the browser can draw and PDFs, and downloads the rest", () => {
    expect(previewKind(file("image/webp", false))).toBe("image");
    expect(previewKind(file("application/pdf", false))).toBe("pdf");
    expect(previewKind(file("image/heic", false))).toBeNull();
    expect(previewKind(file("text/csv", false))).toBeNull();
  });

  it("edits only photos with a thumbnail that the member may delete", () => {
    expect(mayEditPhoto(file("image/png", true))).toBe(true);
    expect(mayEditPhoto(file("image/png", true, false))).toBe(false);
    expect(mayEditPhoto(file("image/webp", false))).toBe(false);
    // A PDF has a thumbnail of its first page but is no photo
    expect(mayEditPhoto(file("application/pdf", true))).toBe(false);
  });

  it("turns a quarter at a time and swaps the sides", () => {
    expect(turn(0, "left")).toBe(270);
    expect(turn(270, "right")).toBe(0);
    expect(rotatedSize(400, 300, 90)).toEqual({ width: 300, height: 400 });
    expect(rotatedSize(400, 300, 180)).toEqual({ width: 400, height: 300 });
  });

  it("crops between two dragged points in either direction, ignoring a click", () => {
    expect(cropBetween({ x: 0.8, y: 0.9 }, { x: 0.2, y: -0.5 })).toEqual({
      x: 0.2,
      y: 0,
      width: expect.closeTo(0.6, 5) as number,
      height: 0.9,
    });
    expect(cropBetween({ x: 0.5, y: 0.5 }, { x: 0.505, y: 0.6 })).toBeNull();
    expect(cropPixels(null, 400, 300)).toEqual({ x: 0, y: 0, width: 400, height: 300 });
    expect(cropPixels({ x: 0.25, y: 0.5, width: 0.5, height: 0.5 }, 400, 300)).toEqual({
      x: 100,
      y: 150,
      width: 200,
      height: 150,
    });
  });

  it("saves a GIF as a PNG and keeps JPG and PNG", () => {
    expect(editedFile("site.gif", "image/gif")).toEqual({
      fileName: "site.png",
      contentType: "image/png",
    });
    expect(editedFile("site.JPG", "image/jpeg")).toEqual({
      fileName: "site.JPG",
      contentType: "image/jpeg",
    });
  });
});
