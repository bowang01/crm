package nz.co.fernwork.crm.imports.importjob;

import java.util.UUID;
import org.springframework.data.repository.Repository;

interface ImportJobRepository extends Repository<ImportJob, UUID> {

    ImportJob save(ImportJob job);

    void flush();
}
