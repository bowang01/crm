package nz.co.fernwork.crm.activities.attachment;

import java.time.Instant;
import java.util.UUID;

/** An attachment with its uploader's name, as the queries select it. */
record AttachmentRow(
        UUID id,
        String fileName,
        String contentType,
        long sizeBytes,
        String thumbnailKey,
        UUID customerId,
        UUID leadId,
        UUID projectId,
        UUID ownerId,
        String ownerName,
        Instant createdAt,
        int version) {}
