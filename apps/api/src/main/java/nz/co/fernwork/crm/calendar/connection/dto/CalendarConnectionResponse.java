package nz.co.fernwork.crm.calendar.connection.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;
import nz.co.fernwork.crm.calendar.connection.ConnectionStatus;
import nz.co.fernwork.crm.calendar.provider.CalendarProvider;

/**
 * The signed-in member's Outlook connection. {@code available} is false when the server cannot store tokens
 * (no key configured); {@code local} is true when no Microsoft app is configured and connecting only pretends.
 */
public record CalendarConnectionResponse(
        @Schema(requiredMode = REQUIRED, description = "Whether Outlook can be connected on this server")
        boolean microsoftAvailable,

        @Schema(requiredMode = REQUIRED, description = "Whether Google Calendar can be connected on this server")
        boolean googleAvailable,

        @Schema(requiredMode = REQUIRED, description = "Outlook is the development stand-in")
        boolean microsoftLocal,

        @Schema(requiredMode = REQUIRED, description = "Google Calendar is the development stand-in")
        boolean googleLocal,

        @Schema(requiredMode = REQUIRED) boolean connected,

        @Schema(description = "The connected calendar; a member has one")
        Optional<CalendarProvider> provider,

        Optional<ConnectionStatus> status,
        Optional<String> accountEmail) {}
