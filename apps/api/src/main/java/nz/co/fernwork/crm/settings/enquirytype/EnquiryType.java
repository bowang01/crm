package nz.co.fernwork.crm.settings.enquirytype;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/** What customers ask for. One in use can be hidden, not deleted. */
@Entity
@Table(name = "enquiry_types")
public class EnquiryType extends BaseEntity {

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected EnquiryType() {}

    EnquiryType(String name) {
        this.name = name;
        this.active = true;
    }

    void change(String newName, boolean newActive) {
        name = newName;
        active = newActive;
    }

    boolean isActive() {
        return active;
    }

    void delete(Instant now) {
        markDeleted(now);
    }
}
