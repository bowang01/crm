package nz.co.fernwork.crm.messaging.message.dto;

import java.util.Optional;

/** Where a message from a record goes by default: the person's email and phone, when the record has them. */
public record MessageContextResponse(Optional<String> email, Optional<String> phone) {}
