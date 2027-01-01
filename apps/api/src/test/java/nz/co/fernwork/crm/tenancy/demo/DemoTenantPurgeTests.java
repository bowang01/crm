package nz.co.fernwork.crm.tenancy.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class DemoTenantPurgeTests {

    @Test
    void deletesFromEveryTableInOneStatement() {
        assertEquals(
                "with d_leads as (delete from leads where tenant_id = :tenantId),"
                        + " d_roles as (delete from roles where tenant_id = :tenantId) select 1",
                DemoTenantPurge.statement(List.of("leads", "roles")));
    }

    @Test
    void refusesANameThatIsNotAPlainTableName() {
        assertThrows(
                IllegalArgumentException.class,
                () -> DemoTenantPurge.statement(List.of("leads", "roles; drop table users")));
        assertThrows(IllegalArgumentException.class, () -> DemoTenantPurge.statement(List.of("\"Leads\"")));
    }

    @Test
    void refusesToBuildAStatementWithoutTables() {
        assertThrows(IllegalArgumentException.class, () -> DemoTenantPurge.statement(List.of()));
    }
}
