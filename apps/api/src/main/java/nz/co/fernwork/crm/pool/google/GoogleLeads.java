package nz.co.fernwork.crm.pool.google;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import nz.co.fernwork.crm.pool.PlatformLead;
import nz.co.fernwork.crm.pool.google.dto.GoogleLeadRequest;
import nz.co.fernwork.crm.pool.google.dto.GoogleLeadRequest.Column;

/**
 * Turns what a Google Ads lead form sent into a lead for the pool (docs/adr/0013-lead-ad-intake.md). The fields are
 * found by column_id: the name from FULL_NAME, else FIRST_NAME and LAST_NAME; the email from EMAIL, else WORK_EMAIL;
 * the phone from PHONE_NUMBER, else WORK_PHONE; the company from COMPANY_NAME. Every other answer goes into the
 * message as "label: value".
 */
final class GoogleLeads {

    private GoogleLeads() {}

    static PlatformLead.Sent toSent(GoogleLeadRequest request) {
        Map<String, Column> byId = new LinkedHashMap<>();
        List<Column> columns = request.userColumnData() == null ? List.of() : request.userColumnData();
        for (Column column : columns) {
            if (column != null && column.columnId() != null && value(column).isPresent()) {
                byId.putIfAbsent(column.columnId().strip().toUpperCase(Locale.ROOT), column);
            }
        }
        List<String> used = new ArrayList<>();
        Optional<String> name = take(byId, used, "FULL_NAME").or(() -> {
            Optional<String> first = take(byId, used, "FIRST_NAME");
            Optional<String> last = take(byId, used, "LAST_NAME");
            String joined = (first.orElse("") + " " + last.orElse("")).strip();
            return joined.isEmpty() ? Optional.empty() : Optional.of(joined);
        });
        Optional<String> email = take(byId, used, "EMAIL").or(() -> take(byId, used, "WORK_EMAIL"));
        Optional<String> phone = take(byId, used, "PHONE_NUMBER").or(() -> take(byId, used, "WORK_PHONE"));
        Optional<String> company = take(byId, used, "COMPANY_NAME");
        List<String> answers = byId.entrySet().stream()
                .filter(entry -> !used.contains(entry.getKey()))
                .map(entry -> label(entry.getKey(), entry.getValue()) + ": "
                        + value(entry.getValue()).orElseThrow())
                .toList();
        return new PlatformLead.Sent(
                "google:" + request.leadId().strip(), name, email, phone, company, answers, detail(request));
    }

    private static String detail(GoogleLeadRequest request) {
        return Boolean.TRUE.equals(request.isTest()) ? "Google Ads (test)" : "Google Ads";
    }

    private static Optional<String> take(Map<String, Column> byId, List<String> used, String id) {
        Column column = byId.get(id);
        if (column == null) {
            return Optional.empty();
        }
        used.add(id);
        return value(column);
    }

    private static Optional<String> value(Column column) {
        return Optional.ofNullable(column.stringValue()).map(String::strip).filter(text -> !text.isEmpty());
    }

    /** The label Google sent, else the id made readable: POSTAL_CODE becomes "Postal code". */
    private static String label(String id, Column column) {
        Optional<String> sent =
                Optional.ofNullable(column.columnName()).map(String::strip).filter(text -> !text.isEmpty());
        if (sent.isPresent()) {
            return sent.get();
        }
        String words = id.replace('_', ' ').toLowerCase(Locale.ROOT);
        return words.isEmpty() ? id : Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }
}
