package nz.co.fernwork.crm.settings.quotepackage;

import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

interface QuotePackageLineRepository extends Repository<QuotePackageLine, UUID> {

    QuotePackageLine save(QuotePackageLine row);

    List<QuotePackageLine> findByPackageId(UUID packageId);
}
