package nz.co.fernwork.crm.sales.customer;

import java.util.UUID;
import org.springframework.data.repository.Repository;

interface MarketingConsentChangeRepository extends Repository<MarketingConsentChange, UUID> {

    MarketingConsentChange save(MarketingConsentChange change);
}
