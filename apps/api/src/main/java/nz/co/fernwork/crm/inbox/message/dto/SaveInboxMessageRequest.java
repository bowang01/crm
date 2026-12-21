package nz.co.fernwork.crm.inbox.message.dto;

import java.util.Optional;
import java.util.UUID;

/** The record to save the message to: exactly one of a customer, a lead and a project. */
public record SaveInboxMessageRequest(Optional<UUID> customerId, Optional<UUID> leadId, Optional<UUID> projectId) {}
