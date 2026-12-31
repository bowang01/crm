package nz.co.fernwork.crm.tenancy.spi;

import java.util.UUID;

/**
 * Called when a tenant is created, inside its transaction with the new tenant bound. Other modules
 * implement it to add their defaults, e.g. settings adds the lifecycle stages and tenant settings.
 */
public interface TenantCreatedListener {

    void tenantCreated(UUID tenantId);
}
