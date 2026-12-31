package nz.co.fernwork.crm.pool;

/** The name of a lead made from a pool enquiry in one step (docs/domain-model.md, "Pool"). */
final class PoolLeadNames {

    static final int MAX_LENGTH = 200;

    private PoolLeadNames() {}

    /**
     * The enquiry's detail (a platform's job title, or the subject of the mail it came in), else "Enquiry from" and
     * the person's name; cut to the length of a lead name.
     */
    static String of(String sourceDetail, String personName) {
        String detail = sourceDetail == null ? "" : sourceDetail.strip();
        String name = detail.isEmpty() ? "Enquiry from " + personName.strip() : detail;
        return name.length() > MAX_LENGTH ? name.substring(0, MAX_LENGTH).strip() : name;
    }
}
