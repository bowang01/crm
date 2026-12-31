package nz.co.fernwork.crm.settings.lifecyclestage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * A lead stage, project status or customer status of one tenant. Stages with an outcome are fixed:
 * they always come after the open stages and only their colour can change.
 */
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
        // Only a lead stage can need a quote
        this.needsQuote = kind == StageKind.LEAD && needsQuote;
    }

    static LifecycleStage open(StageKind kind, String name, String color, int position, boolean needsQuote) {
        return new LifecycleStage(kind, name, color, position, null, needsQuote);
    }

    boolean isFixed() {
        return outcome != null;
    }

    /** Name, colour and the quote rule of an open stage. */
    void changeOpenStage(String newName, String newColor, boolean newNeedsQuote) {
        if (isFixed()) {
            throw new CrmException(ErrorCode.CONFLICT, "A fixed stage keeps its name");
        }
        name = newName;
        color = newColor;
        needsQuote = kind == StageKind.LEAD && newNeedsQuote;
    }

    void changeColor(String newColor) {
        color = newColor;
    }

    /**
     * A placeholder name, so that stages can swap names in one save without breaking the unique
     * name index before the final names are written.
     */
    void renameForSwap() {
        name = "~" + getId();
    }

    void moveTo(int newPosition) {
        position = newPosition;
    }

    void delete(Instant now) {
        if (isFixed()) {
            throw new CrmException(ErrorCode.CONFLICT, "A fixed stage cannot be deleted");
        }
        markDeleted(now);
    }

    public StageKind getKind() {
        return kind;
    }

    public String getName() {
        return name;
    }

    public String getColor() {
        return color;
    }

    public int getPosition() {
        return position;
    }

    public Optional<StageOutcome> getOutcome() {
        return Optional.ofNullable(outcome);
    }

    public boolean isNeedsQuote() {
        return needsQuote;
    }
}
