package nz.co.fernwork.crm.activities.notification.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.notification.NotificationEntityType;
import nz.co.fernwork.crm.activities.notification.NotificationType;

/**
 * One notification. The frontend builds the text and the link from type and entity. recordName is missing
 * when the record is gone or the member may not open it.
 */
public record NotificationResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) NotificationType type,
        Optional<NotificationEntityType> entityType,
        Optional<UUID> entityId,
        Optional<String> recordName,
        @Schema(requiredMode = REQUIRED) boolean read,
        @Schema(requiredMode = REQUIRED) Instant createdAt) {}
