import { describe, expect, it } from "vitest";
import { attachmentLimitError, fileSize } from "./attachments";

const MB = 1024 * 1024;

describe("attachmentLimitError", () => {
  it("allows up to ten files of ten megabytes together", () => {
    expect(attachmentLimitError([{ sizeBytes: 5 * MB }], [{ size: 5 * MB }])).toBeNull();
    expect(attachmentLimitError([{ sizeBytes: 5 * MB }], [{ size: 5 * MB + 1 }])).toBe(
      "messaging.attachmentsTooLarge",
    );
    const nine = Array.from({ length: 9 }, () => ({ sizeBytes: 1 }));
    expect(attachmentLimitError(nine, [{ size: 1 }])).toBeNull();
    expect(attachmentLimitError(nine, [{ size: 1 }, { size: 1 }])).toBe(
      "messaging.attachmentsTooMany",
    );
  });
});

describe("fileSize", () => {
  it("shows kilobytes below a megabyte and megabytes above", () => {
    expect(fileSize(200, "en-NZ")).toBe("1 KB");
    expect(fileSize(300 * 1024, "en-NZ")).toBe("300 KB");
    expect(fileSize(2.5 * MB, "en-NZ")).toBe("2.5 MB");
  });
});
