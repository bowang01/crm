# 0005 File storage

- Date: 2026-12-19
- Status: Accepted; changed by ADR 0021 (PDF thumbnails, viewing pictures and PDFs, replacing an edited photo)

## Context

- Users attach files and photos (site photos, signed quotes, plans, PDFs) to a customer, lead or project. The table `attachments` holds the metadata; the content must live outside the database (docs/database-schema.md)
- Tenants must never see each other's files, and a file must be as hidden as the record it belongs to, so a file cannot be served by a web server straight from a folder
- Options considered:
  - Disk on the VPS, in a Docker volume: no extra account, cost or dependency; the volume has to be part of the backups; the disk limits the total size
  - S3-compatible object storage (Cloudflare R2, AWS S3): no size limit and simple backups, but it needs an account, keys, running costs and the AWS SDK as a dependency

## Decision

- Files are stored on the disk of the VPS, in the Docker volume `files-data` mounted at `/data/files` (property `crm.files.root`, environment variable `CRM_FILES_ROOT`)
- A file is stored under the key `<tenant_id>/<random uuid>`; the thumbnail of a photo under the same key plus `.thumb`. The name the user gave is only kept in the database, so it can never reach a path
- Files are read and written only through the API (`/api/v1/attachments/...`), which checks the tenant and whether the member may open the record first. No folder is served directly
- Code depends on one interface, `FileStorage`; `DiskFileStorage` is the only implementation now. S3 means adding another implementation and a configuration switch, with no change to the callers
- Limits: 20 MB a file, one file per upload request. Allowed types by extension: JPG, PNG, GIF, WebP, HEIC, PDF, Word, Excel, PowerPoint, TXT and CSV. SVG and HTML are refused because they can run scripts
- Photos (JPG, PNG, GIF) are decoded on upload and get a thumbnail of at most 640 pixels, made with the JDK's ImageIO (no new dependency). Big pictures are read with subsampling, and more than 50 million pixels is refused, so one upload cannot fill the heap. Other files are stored as they are; PDF, Office, WebP and HEIC files must start with the bytes of their format
- The EXIF rotation of phone photos is not applied: a portrait photo can show sideways in the thumbnail (the download is unchanged). HEIC and WebP get no thumbnail and show as files
- Downloads are sent as `attachment` with `X-Content-Type-Options: nosniff` and a Content-Security-Policy that allows nothing; only the thumbnail, which the server made itself, is shown inline
- Deleting an attachment only soft-deletes its row; the file stays on disk until the privacy purge of Sprint 10, which removes the files of purged records

## Consequences

- The volume `files-data` must be added to the nightly backup (docs/adr/0001-initial-architecture.md, Backups) before the first production deployment; it is on the list of Sprint 10
- A file is written before its row is committed. When the transaction rolls back, the file is removed again; a crash in between can leave an unreferenced file, which a later clean-up job can find by comparing keys with the table
- Moving to several API servers or to a bigger disk later means the S3 implementation of `FileStorage`; existing keys are copied as they are
- Virus scanning is not done in phase 1
