package nz.co.fernwork.crm.sales.customer;

import java.util.Optional;
import java.util.UUID;

/**
 * The customer a new lead belongs to, locked, with the person's details the lead keeps, the checked owner
 * with their team, and whether the source needs a privacy notice.
 */
public record LeadCustomer(
        UUID customerId, LeadPerson person, UUID ownerId, Optional<UUID> ownerTeamId, boolean thirdPartySource) {}
