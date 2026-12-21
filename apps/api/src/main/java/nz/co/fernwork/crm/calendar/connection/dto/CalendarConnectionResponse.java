package nz.co.fernwork.crm.calendar.connection.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;
import nz.co.fernwork.crm.calendar.connection.ConnectionStatus;

/**
 * The signed-in member's Outlook connection. {@code available} is false when the server cannot store tokens
 * (no key configured); {@code local} is true when no Microsoft app is configured and connecting only pretends.
 */
public record CalendarConnectionResponse(
        @Schema(requiredMode = REQUIRED) boolean available,
        @Schema(requiredMode = REQUIRED) boolean local,
        @Schema(requiredMode = REQUIRED) boolean connected,
        Optional<ConnectionStatus> status,
        Optional<String> accountEmail) {}
