package nz.co.fernwork.crm.sales.customer;

import java.util.Optional;
import java.util.UUID;

/**
 * Filters of the customer list. q matches part of the name, company or email (case ignored), or the
 * digits of the phone number when it holds at least three digits. enquiryOnly true lists only customers
 * without an owner, false only those with one.
 */
public record CustomerListFilter(
        Optional<String> q,
        Optional<UUID> stageId,
        Optional<Boolean> enquiryOnly,
        Optional<UUID> sourceId,
        Optional<UUID> ownerId) {}
