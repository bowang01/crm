package nz.co.fernwork.crm.imports.importjob;

/** Where an import stands (import_jobs.status). Imports run inside the request, so they end COMPLETED. */
public enum ImportJobStatus {
    PENDING,
    RUNNING,
    COMPLETED,
    FAILED
}
