package nz.co.fernwork.crm.settings.quotepackage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/**
 * A standard quote: services of the price list that are often quoted together. A quote copies its
 * lines, so nothing links to it and it can always be deleted.
 */
@Entity
@Table(name = "quote_packages")
public class QuotePackage extends BaseEntity {

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    protected QuotePackage() {}

    QuotePackage(String name) {
        this.name = name;
    }

    void rename(String newName) {
        name = newName;
    }

    void delete(Instant now) {
        markDeleted(now);
    }
}
