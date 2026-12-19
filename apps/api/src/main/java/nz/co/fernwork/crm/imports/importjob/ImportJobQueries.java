package nz.co.fernwork.crm.imports.importjob;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.imports.importjob.dto.ImportJobResponse;
import nz.co.fernwork.crm.imports.importjob.dto.ImportJobResponse.ImportErrorResponse;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the imports of one tenant. Plain SQL with the tenant and soft-delete conditions. */
@Component
class ImportJobQueries {

    private static final String SELECT = """
            select id, entity_type, status, file_name, total_rows, imported_rows, failed_rows,
                   errors::text as errors, completed_at
            from import_jobs where tenant_id = ? and deleted_at is null
            """;

    private final JdbcClient jdbcClient;
    private final JsonMapper jsonMapper;

    ImportJobQueries(JdbcClient jdbcClient, JsonMapper jsonMapper) {
        this.jdbcClient = jdbcClient;
        this.jsonMapper = jsonMapper;
    }

    PageResponse<ImportJobResponse> list(UUID tenantId, PageParams page) {
        List<ImportJobResponse> items = jdbcClient
                .sql(SELECT + " order by created_at desc, id limit ? offset ?")
                .params(tenantId, page.pageSize(), page.offset())
                .query(this::map)
                .list();
        long total = jdbcClient
                .sql("select count(*) from import_jobs where tenant_id = ? and deleted_at is null")
                .params(tenantId)
                .query(Long.class)
                .single();
        return new PageResponse<>(items, page.page(), page.pageSize(), total);
    }

    Optional<ImportJobResponse> find(UUID tenantId, UUID id) {
        return jdbcClient
                .sql(SELECT + " and id = ?")
                .params(tenantId, id)
                .query(this::map)
                .optional();
    }

    private ImportJobResponse map(ResultSet rs, int row) throws SQLException {
        List<ImportErrorResponse> errors = new ArrayList<>();
        String json = rs.getString("errors");
        if (json != null) {
            for (JsonNode node : jsonMapper.readTree(json)) {
                errors.add(new ImportErrorResponse(
                        node.get("row").asInt(),
                        node.get("field").asString(),
                        node.get("code").asString()));
            }
        }
        return new ImportJobResponse(
                rs.getObject("id", UUID.class),
                ImportEntityType.valueOf(rs.getString("entity_type")),
                ImportJobStatus.valueOf(rs.getString("status")),
                rs.getString("file_name"),
                rs.getInt("total_rows"),
                rs.getInt("imported_rows"),
                rs.getInt("failed_rows"),
                errors,
                Optional.ofNullable(rs.getObject("completed_at", OffsetDateTime.class))
                        .map(OffsetDateTime::toInstant));
    }
}
