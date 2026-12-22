package nz.co.fernwork.crm.sales.customer;

import java.util.Optional;
import java.util.UUID;

/**
 * Whom a new lead is for: a customer the member chose (customerId), or a person, who is matched to a known
 * customer by email or phone or becomes a new customer. Values are already cleaned.
 */
public record NewLeadCustomer(
        Optional<UUID> customerId,
        Optional<LeadPerson> person,
        Optional<UUID> sourceId,
        Optional<String> sourceDetail,
        Optional<UUID> enquiryTypeId,
        UUID ownerId) {}
