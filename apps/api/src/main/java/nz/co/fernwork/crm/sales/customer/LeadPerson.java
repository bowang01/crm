package nz.co.fernwork.crm.sales.customer;

import java.util.Optional;

/** The person of a lead as given, already cleaned: stripped, blank is empty. */
public record LeadPerson(
        String name,
        Optional<String> companyName,
        Optional<String> jobTitle,
        Optional<String> phone,
        Optional<String> email) {}
