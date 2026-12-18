package nz.co.fernwork.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Every table and column has a comment (docs/db-migration.md, step 3). */
@IntegrationTest
class SchemaCommentsTests {

    private static final String SCHEMAS = "('public', 'session')";

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void everyTableHasAComment() {
        List<String> missing =
                jdbcClient.sql("""
                        select t.table_schema || '.' || t.table_name
                        from information_schema.tables t
                        where t.table_schema in %s and t.table_type = 'BASE TABLE'
                          and t.table_name <> 'flyway_schema_history'
                          and obj_description((quote_ident(t.table_schema) || '.' || quote_ident(t.table_name))::regclass, 'pg_class') is null
                        order by 1
                        """.formatted(SCHEMAS)).query(String.class).list();
        assertThat(missing).isEmpty();
    }

    @Test
    void everyColumnHasAComment() {
        List<String> missing =
                jdbcClient.sql("""
                        select c.table_schema || '.' || c.table_name || '.' || c.column_name
                        from information_schema.columns c
                        join information_schema.tables t
                          on t.table_schema = c.table_schema and t.table_name = c.table_name and t.table_type = 'BASE TABLE'
                        where c.table_schema in %s and c.table_name <> 'flyway_schema_history'
                          and col_description((quote_ident(c.table_schema) || '.' || quote_ident(c.table_name))::regclass, c.ordinal_position) is null
                        order by 1
                        """.formatted(SCHEMAS)).query(String.class).list();
        assertThat(missing).isEmpty();
    }
}
