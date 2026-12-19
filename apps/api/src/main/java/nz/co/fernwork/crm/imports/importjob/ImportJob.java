package nz.co.fernwork.crm.imports.importjob;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * One CSV import and what came of it. It keeps the row numbers, columns and error codes of the rows that
 * failed, never the values (privacy: no personal information in logs or reports).
 */
@Entity
@Table(name = "import_jobs")
public class ImportJob extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", nullable = false, updatable = false, length = 30)
    private ImportEntityType entityType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private ImportJobStatus status;

    @Column(name = "file_name", nullable = false, updatable = false, length = 300)
    private String fileName;

    @Column(name = "total_rows", nullable = false)
    private int totalRows;

    @Column(name = "imported_rows", nullable = false)
    private int importedRows;

    @Column(name = "failed_rows", nullable = false)
    private int failedRows;

    /** JSON list of {row, column, code}. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "errors")
    private String errors;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected ImportJob() {}

    static ImportJob completed(
            ImportEntityType entityType,
            String fileName,
            int totalRows,
            int importedRows,
            int failedRows,
            String errors,
            Instant now) {
        ImportJob job = new ImportJob();
        job.entityType = entityType;
        job.status = ImportJobStatus.COMPLETED;
        job.fileName = fileName;
        job.totalRows = totalRows;
        job.importedRows = importedRows;
        job.failedRows = failedRows;
        job.errors = errors;
        job.completedAt = now;
        return job;
    }
}
