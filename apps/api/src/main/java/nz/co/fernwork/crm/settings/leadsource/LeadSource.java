package nz.co.fernwork.crm.settings.leadsource;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/**
 * Where customers and leads come from. A third-party source needs a privacy notice (IPP3A). The kind
 * never changes, because records arrived that way; a source in use can be hidden, not deleted.
 */
@Entity
@Table(name = "lead_sources")
public class LeadSource extends BaseEntity {

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 30)
    private LeadSourceKind kind;

    @Column(name = "is_third_party", nullable = false)
    private boolean thirdParty;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected LeadSource() {}

    LeadSource(String name, LeadSourceKind kind, boolean thirdParty) {
        this.name = name;
        this.kind = kind;
        this.thirdParty = isThirdParty(kind, thirdParty);
        this.active = true;
    }

    void change(String newName, boolean newThirdParty, boolean newActive) {
        name = newName;
        thirdParty = isThirdParty(kind, newThirdParty);
        active = newActive;
    }

    boolean isThirdParty() {
        return thirdParty;
    }

    boolean isActive() {
        return active;
    }

    void delete(Instant now) {
        markDeleted(now);
    }

    /** A platform collects the person's details, so its enquiries always need the notice. */
    private static boolean isThirdParty(LeadSourceKind kind, boolean thirdParty) {
        return kind == LeadSourceKind.PLATFORM || thirdParty;
    }
}
