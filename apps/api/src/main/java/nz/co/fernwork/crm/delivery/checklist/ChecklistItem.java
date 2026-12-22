package nz.co.fernwork.crm.delivery.checklist;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/** One check of a project checklist. */
@Entity
@Table(name = "project_checklist_items")
public class ChecklistItem extends BaseEntity {

    static final int MAX_TEXT = 200;

    @Column(name = "checklist_id", nullable = false, updatable = false)
    private UUID checklistId;

    @Column(name = "line_no", nullable = false)
    private int lineNo;

    @Column(name = "text", nullable = false, length = MAX_TEXT)
    private String text;

    @Column(name = "is_done", nullable = false)
    private boolean done;

    protected ChecklistItem() {}

    static ChecklistItem add(UUID checklistId, int lineNo, String text, boolean done) {
        ChecklistItem item = new ChecklistItem();
        item.checklistId = checklistId;
        item.lineNo = lineNo;
        item.text = text;
        item.done = done;
        return item;
    }

    void change(String newText, boolean isDone) {
        text = newText;
        done = isDone;
    }

    /** Taken off the list; the row is hidden. */
    void remove(Instant now) {
        markDeleted(now);
    }

    int getLineNo() {
        return lineNo;
    }

    String getText() {
        return text;
    }

    boolean isDone() {
        return done;
    }
}
