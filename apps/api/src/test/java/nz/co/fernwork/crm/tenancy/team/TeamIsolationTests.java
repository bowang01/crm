package nz.co.fernwork.crm.tenancy.team;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import nz.co.fernwork.crm.IntegrationTest;
import nz.co.fernwork.crm.TestData;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The tenant condition and the soft-delete filter, also when loading by id. */
@IntegrationTest
class TeamIsolationTests {

    @Autowired
    TestData testData;

    @Autowired
    TenantTransactionRunner tenantTransactionRunner;

    @Autowired
    TeamService teamService;

    @Autowired
    TeamRepository teamRepository;

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void anotherTenantCannotLoadTheTeam() {
        UUID tenantA = testData.createTenant("Tenant A");
        UUID tenantB = testData.createTenant("Tenant B");
        UUID team = tenantTransactionRunner.inTenant(tenantA, () -> teamService.create("Auckland"));

        assertThat(tenantTransactionRunner.inTenant(tenantA, () -> teamRepository.findById(team)))
                .isPresent();
        assertThat(tenantTransactionRunner.inTenant(tenantB, () -> teamRepository.findById(team)))
                .isEmpty();
    }

    @Test
    void deletedTeamIsHiddenAlsoWhenLoadedById() {
        UUID tenant = testData.createTenant("Soft Delete Ltd");
        UUID team = tenantTransactionRunner.inTenant(tenant, () -> teamService.create("Wellington"));
        jdbcClient
                .sql("update teams set deleted_at = now() where id = ?")
                .param(team)
                .update();

        assertThat(tenantTransactionRunner.inTenant(tenant, () -> teamRepository.findById(team)))
                .isEmpty();
    }

    @Test
    void withoutTenantNothingIsFound() {
        UUID tenant = testData.createTenant("No Tenant Ltd");
        UUID team = tenantTransactionRunner.inTenant(tenant, () -> teamService.create("Christchurch"));

        assertThat(teamRepository.findById(team)).isEmpty();
    }
}
