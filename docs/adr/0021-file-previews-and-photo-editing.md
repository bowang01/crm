# 0021 File previews and photo editing

- Date: 2026-12-31
- Status: Accepted
- Changes: ADR 0005 (PDFs get a thumbnail; a photo can be replaced by its edited copy; pictures and PDFs are viewed in the page)

## Context

- Members look at site photos and signed PDFs often. Downloading a file to look at it is slow, and only photos showed a preview, so the files card mixed a photo grid with a plain list
- Phone photos often arrive sideways (ADR 0005 does not apply the EXIF rotation) or show more than the job
- The JDK draws JPG, PNG and GIF but not PDF. OpenPDF (ADR 0004) writes PDFs and cannot draw them

## Decision

- Thumbnails of PDFs: on upload, Apache PDFBox 3 (Apache 2.0) draws the first page as a JPEG of at most 640 pixels, stored like a photo's thumbnail. The parser keeps at most 64 MB in memory and writes nothing to disk. A PDF that cannot be drawn (locked, broken) is still stored, without a thumbnail. PDFs uploaded before this have none
- The files card lists every file the same way: a 48-pixel preview (the thumbnail, or a file icon), the name, size, uploader and date, and the actions
- Viewing: pictures the browser can draw (JPG, PNG, GIF, WebP) and PDFs open in a dialog in the middle of the screen. A picture loads from the download URL. A PDF is fetched from it and shown from a blob: URL, because the API forbids framing its answers and sends files as downloads with a sandbox policy; this way neither changes
- Editing: whoever may delete a JPG, PNG or GIF (the uploader or an admin) can turn it by quarter turns and crop it. The browser draws the result on a canvas (no new npm dependency) and sends it to `POST /api/v1/attachments/{id}/replace` with the version it started from. The server checks it like an upload, stores it as a new file on the same records with the same uploader and a new thumbnail, and deletes the original. The original's content stays until the privacy purge, which reaches deleted files. Overwriting the content in place would leave the old content where the purge cannot find it. A GIF is saved as a PNG, because browsers cannot write GIFs

## Consequences

- One new Maven dependency (pdfbox, about 3 MB with fontbox and pdfbox-io). Drawing a PDF costs CPU during the upload request, before the transaction, like decoding a photo
- An edited photo gets a new id and upload time; the old one is gone from lists, like a deleted file
- HEIC still shows as a file and is only downloaded
