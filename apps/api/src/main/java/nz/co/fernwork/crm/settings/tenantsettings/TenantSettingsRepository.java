package nz.co.fernwork.crm.settings.tenantsettings;

import java.util.UUID;
import org.springframework.data.repository.Repository;

interface TenantSettingsRepository extends Repository<TenantSettings, UUID> {

    TenantSettings save(TenantSettings settings);
}
