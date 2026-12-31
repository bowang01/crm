package nz.co.fernwork.crm.inbox.message.dto;

import java.util.Optional;
import java.util.UUID;

/** The record to link the conversation to: exactly one of a customer, a lead and a project. */
public record LinkConversationRequest(Optional<UUID> customerId, Optional<UUID> leadId, Optional<UUID> projectId) {}
