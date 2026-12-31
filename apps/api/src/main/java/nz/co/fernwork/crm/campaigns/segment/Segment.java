package nz.co.fernwork.crm.campaigns.segment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A named rule that picks customers; who matches is worked out when needed. */
@Entity
@Table(name = "segments")
public class Segment extends BaseEntity {

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "rule", nullable = false)
    private SegmentRule rule;

    protected Segment() {}

    static Segment create(String name, SegmentRule rule) {
        Segment segment = new Segment();
        segment.change(name, rule);
        return segment;
    }

    void change(String newName, SegmentRule newRule) {
        name = newName;
        rule = newRule;
    }

    void delete(Instant now) {
        markDeleted(now);
    }

    String getName() {
        return name;
    }

    SegmentRule getRule() {
        return rule;
    }
}
