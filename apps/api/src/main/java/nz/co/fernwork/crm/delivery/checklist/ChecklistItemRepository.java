package nz.co.fernwork.crm.delivery.checklist;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface ChecklistItemRepository extends Repository<ChecklistItem, UUID> {

    ChecklistItem save(ChecklistItem item);

    @Query("select item from ChecklistItem item where item.checklistId = :checklistId order by item.lineNo")
    List<ChecklistItem> findByChecklist(UUID checklistId);

    void flush();
}
