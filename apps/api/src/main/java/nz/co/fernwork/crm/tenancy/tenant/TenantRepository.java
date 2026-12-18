package nz.co.fernwork.crm.tenancy.tenant;

import java.util.UUID;
import org.springframework.data.repository.Repository;

interface TenantRepository extends Repository<Tenant, UUID> {

    Tenant save(Tenant tenant);
}
