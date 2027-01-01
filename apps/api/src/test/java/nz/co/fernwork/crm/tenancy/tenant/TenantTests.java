package nz.co.fernwork.crm.tenancy.tenant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class TenantTests {

    private static final Instant NOW = Instant.parse("2026-12-25T01:00:00Z");

    @Test
    void onlyTheDemoBusinessIsMarkedDemoAndItStartsActive() {
        Tenant demo = Tenant.openDemo(UUID.randomUUID(), "Fernwork Demo Builders", NOW);

        assertTrue(demo.isDemo());
        assertEquals(TenantStatus.ACTIVE, demo.getStatus());
        assertFalse(open(TenantStatus.ACTIVE).isDemo());
    }

    @Test
    void aBusinessCannotBeOpenedSuspended() {
        assertThrows(IllegalArgumentException.class, () -> open(TenantStatus.SUSPENDED));
    }

    @Test
    void changingToTheSameStatusChangesNothing() {
        assertFalse(open(TenantStatus.TRIAL).changeStatus(TenantStatus.TRIAL, NOW));
    }

    @Test
    void aTrialBecomesActiveAndASuspendedBusinessComesBack() {
        Tenant tenant = open(TenantStatus.TRIAL);

        assertTrue(tenant.changeStatus(TenantStatus.ACTIVE, NOW));
        assertTrue(tenant.changeStatus(TenantStatus.SUSPENDED, NOW));
        assertTrue(tenant.changeStatus(TenantStatus.ACTIVE, NOW));
        assertEquals(TenantStatus.ACTIVE, tenant.getStatus());
    }

    @Test
    void anActiveBusinessDoesNotGoBackToTrial() {
        Tenant tenant = open(TenantStatus.ACTIVE);

        CrmException e = assertThrows(CrmException.class, () -> tenant.changeStatus(TenantStatus.TRIAL, NOW));
        assertEquals(ErrorCode.CONFLICT, e.code());
        assertEquals(TenantStatus.ACTIVE, tenant.getStatus());
    }

    private static Tenant open(TenantStatus status) {
        return Tenant.open(UUID.randomUUID(), "ABC Builders", "Pacific/Auckland", status, NOW);
    }
}
