package nz.co.fernwork.crm.pool.meta;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import nz.co.fernwork.crm.pool.PlatformLead;
import nz.co.fernwork.crm.pool.meta.provider.MetaClient.Field;
import nz.co.fernwork.crm.pool.meta.provider.MetaClient.MetaLead;

/**
 * Turns a Meta lead into a lead for the pool (docs/adr/0013-lead-ad-intake.md). Fields are found by the names of
 * Meta's standard questions: the name from full_name, else first_name and last_name; the email from email, else
 * work_email; the phone from phone_number, else work_phone_number; the company from company_name. Every other
 * answer, also the business's own questions, goes into the message as "label: value".
 */
final class MetaLeads {

    private MetaLeads() {}

    static PlatformLead.Sent toSent(MetaLead lead) {
        Map<String, String> byName = new LinkedHashMap<>();
        Map<String, String> labels = new LinkedHashMap<>();
        for (Field field : lead.fields()) {
            String value = String.join(
                            ", ",
                            field.values().stream()
                                    .map(String::strip)
                                    .filter(text -> !text.isEmpty())
                                    .toList())
                    .strip();
            String key = field.name().strip().toLowerCase(Locale.ROOT);
            if (!value.isEmpty() && !key.isEmpty() && !byName.containsKey(key)) {
                byName.put(key, value);
                labels.put(key, field.name().strip());
            }
        }
        List<String> used = new ArrayList<>();
        Optional<String> name = take(byName, used, "full_name").or(() -> {
            String joined = (take(byName, used, "first_name").orElse("") + " "
                            + take(byName, used, "last_name").orElse(""))
                    .strip();
            return joined.isEmpty() ? Optional.empty() : Optional.of(joined);
        });
        Optional<String> email = take(byName, used, "email").or(() -> take(byName, used, "work_email"));
        Optional<String> phone = take(byName, used, "phone_number").or(() -> take(byName, used, "work_phone_number"));
        Optional<String> company = take(byName, used, "company_name");
        List<String> answers = byName.entrySet().stream()
                .filter(entry -> !used.contains(entry.getKey()))
                .map(entry -> label(labels.get(entry.getKey())) + ": " + entry.getValue())
                .toList();
        return new PlatformLead.Sent("meta:" + lead.id().strip(), name, email, phone, company, answers, detail(lead));
    }

    /** Whether Meta says the lead came from Instagram; any other or no platform counts as Facebook. */
    static boolean fromInstagram(MetaLead lead) {
        return lead.platform()
                .map(platform -> platform.strip().toLowerCase(Locale.ROOT))
                .filter(platform -> platform.equals("ig"))
                .isPresent();
    }

    private static String detail(MetaLead lead) {
        return fromInstagram(lead) ? "Instagram" : "Facebook";
    }

    private static Optional<String> take(Map<String, String> byName, List<String> used, String name) {
        String value = byName.get(name);
        if (value == null) {
            return Optional.empty();
        }
        used.add(name);
        return Optional.of(value);
    }

    /** what_do_you_need? becomes "What do you need?". */
    private static String label(String name) {
        String words = name.replace('_', ' ').strip();
        return words.isEmpty() ? name : Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }
}
