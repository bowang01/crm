package nz.co.fernwork.crm.settings.lifecyclestage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/** A lead stage, project status or customer status of one tenant. Sprint 2 adds editing. */
@Entity
@Table(name = "lifecycle_stages")
public class LifecycleStage extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 30)
    private StageKind kind;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "color", nullable = false, length = 20)
    private String color;

    @Column(name = "position", nullable = false)
    private int position;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", length = 30)
    private StageOutcome outcome;

    @Column(name = "needs_quote", nullable = false)
    private boolean needsQuote;

    protected LifecycleStage() {}

    LifecycleStage(StageKind kind, String name, String color, int position, StageOutcome outcome, boolean needsQuote) {
        this.kind = kind;
        this.name = name;
        this.color = color;
        this.position = position;
        this.outcome = outcome;
        this.needsQuote = needsQuote;
    }
}
