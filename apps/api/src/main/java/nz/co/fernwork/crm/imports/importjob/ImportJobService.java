package nz.co.fernwork.crm.imports.importjob;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.imports.importjob.CustomerCsvReader.CsvRow;
import nz.co.fernwork.crm.imports.importjob.dto.ImportJobResponse;
import nz.co.fernwork.crm.imports.importjob.dto.ImportJobResponse.ImportErrorResponse;
import nz.co.fernwork.crm.sales.spi.CustomerImportService;
import nz.co.fernwork.crm.sales.spi.CustomerImportService.RowProblem;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.json.JsonMapper;

/**
 * Imports customers from a CSV file, for admins and roles that manage settings. The file is read in the
 * request; each row is added on its own (CustomerImportService), so one bad row does not stop the others.
 * The whole file counts as one source, chosen by the caller (a source collected by somebody else makes each
 * new customer need the privacy notice, IPP3A). The result is kept as an import job without any cell values.
 */
@Service
public class ImportJobService {

    static final int MAX_FILE_BYTES = 2 * 1024 * 1024;
    /** Failed rows kept in the report; the count of failed rows is always complete. */
    static final int MAX_REPORTED_ERRORS = 200;

    private final ImportJobRepository importJobRepository;
    private final ImportJobQueries importJobQueries;
    private final CustomerImportService customerImportService;
    private final AuditLogService auditLogService;
    private final TransactionTemplate transactionTemplate;
    private final JsonMapper jsonMapper;
    private final CurrentUser currentUser;
    private final Clock clock;

    ImportJobService(
            ImportJobRepository importJobRepository,
            ImportJobQueries importJobQueries,
            CustomerImportService customerImportService,
            AuditLogService auditLogService,
            TransactionTemplate transactionTemplate,
            JsonMapper jsonMapper,
            CurrentUser currentUser,
            Clock clock) {
        this.importJobRepository = importJobRepository;
        this.importJobQueries = importJobQueries;
        this.customerImportService = customerImportService;
        this.auditLogService = auditLogService;
        this.transactionTemplate = transactionTemplate;
        this.jsonMapper = jsonMapper;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    public PageResponse<ImportJobResponse> list(PageParams page) {
        return transactionTemplate.execute(
                status -> importJobQueries.list(requireMayImport().tenantId(), page));
    }

    /** Not transactional as a whole: every row has its own transaction, then the report is saved. */
    public ImportJobResponse importCustomers(
            MultipartFile file, Optional<UUID> sourceId, Optional<String> sourceDetail, Optional<UUID> ownerId) {
        CurrentMember member = requireMayImport();
        if (file.isEmpty() || file.getSize() > MAX_FILE_BYTES) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The file must be between 1 byte and 2 MB");
        }
        List<CsvRow> rows;
        try {
            rows = CustomerCsvReader.read(file.getBytes());
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the upload", e);
        }
        List<ImportErrorResponse> errors = new ArrayList<>();
        int imported = 0;
        int failed = 0;
        for (CsvRow row : rows) {
            Optional<RowProblem> problem =
                    customerImportService.importOne(row.customer(), sourceId, sourceDetail, ownerId);
            if (problem.isEmpty()) {
                imported++;
            } else {
                // A problem of the whole row on the first row means the source or owner is refused: stop
                if (row == rows.get(0) && problem.get().field().isEmpty()) {
                    throw new CrmException(
                            ErrorCode.valueOf(problem.get().code()), "The source or owner is not accepted");
                }
                failed++;
                if (errors.size() < MAX_REPORTED_ERRORS) {
                    errors.add(new ImportErrorResponse(
                            row.line(), problem.get().field(), problem.get().code()));
                }
            }
        }
        int importedRows = imported;
        int failedRows = failed;
        String report = jsonMapper.writeValueAsString(errors);
        String name = fileName(file);
        return transactionTemplate.execute(status -> {
            ImportJob job = importJobRepository.save(ImportJob.completed(
                    ImportEntityType.CUSTOMER, name, rows.size(), importedRows, failedRows, report, clock.instant()));
            auditLogService.recordImport(member.userId(), job.getId(), importedRows, failedRows);
            // The query below reads with plain SQL, so the new row must be written first
            importJobRepository.flush();
            return importJobQueries
                    .find(member.tenantId(), job.getId())
                    .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        });
    }

    /** The name of the upload without folders, cut to fit the column. */
    private static String fileName(MultipartFile file) {
        String name = Optional.ofNullable(file.getOriginalFilename()).orElse("import.csv");
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        return name.isBlank() ? "import.csv" : name.substring(0, Math.min(name.length(), 300));
    }

    private CurrentMember requireMayImport() {
        CurrentMember member = currentUser.requireMember();
        if (!member.may(Permission.MANAGE_SETTINGS)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member;
    }
}
