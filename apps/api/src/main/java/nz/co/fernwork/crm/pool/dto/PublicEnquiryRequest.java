package nz.co.fernwork.crm.pool.dto;

/**
 * What a website form or a platform sends to an intake address (docs/adr/0006-pool-intake.md), as JSON or
 * as a plain form post. A name and an email or phone are needed; they and the lengths of the fields (name 200, email 256,
 * phone 30, company 200, message 5000, type 100, detail 300) are checked by PoolIntakeService after the
 * honeypot, so a robot always gets the same answer. website is the honeypot: a hidden input people never fill. type is
 * the name of one of the business's enquiry types; an unknown name is ignored. detail says where it came
 * from, e.g. the page. consentEmail and consentSms are
 * the person's tick for marketing on that channel.
 */
public record PublicEnquiryRequest(
        String name,
        String email,
        String phone,
        String company,
        String message,
        String type,
        String detail,
        String website,
        Boolean consentEmail,
        Boolean consentSms) {}
