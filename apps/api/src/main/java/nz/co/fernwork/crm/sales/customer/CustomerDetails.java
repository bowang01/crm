package nz.co.fernwork.crm.sales.customer;

import java.util.Optional;
import java.util.UUID;

/** The details of a customer that can be edited, already stripped; blank values are empty. */
record CustomerDetails(
        String name,
        Optional<String> companyName,
        Optional<String> jobTitle,
        Optional<String> phone,
        Optional<String> email,
        Optional<String> addressLine1,
        Optional<String> addressLine2,
        Optional<String> suburb,
        Optional<String> city,
        Optional<String> postcode,
        Optional<UUID> enquiryTypeId,
        Optional<String> remark) {}
