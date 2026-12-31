package nz.co.fernwork.crm.settings.spi;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import nz.co.fernwork.crm.settings.enquirytype.EnquiryTypeService;
import nz.co.fernwork.crm.settings.leadsource.LeadSourceService;
import nz.co.fernwork.crm.settings.lifecyclestage.LifecycleStageService;
import nz.co.fernwork.crm.settings.lifecyclestage.StageKind;
import nz.co.fernwork.crm.settings.serviceitem.ServiceItemService;
import nz.co.fernwork.crm.settings.tenantsettings.TenantSettingsService;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Settings rows that customers, leads and projects link to. Each method locks the row for share in the
 * caller's transaction, so it cannot be deleted before the link is written (docs/architecture.md,
 * "Settings rows in use"). Callers lock their own record first.
 */
@Service
public class SettingsLinkService {

    private final LeadSourceService leadSourceService;
    private final EnquiryTypeService enquiryTypeService;
    private final LifecycleStageService lifecycleStageService;
    private final TenantSettingsService tenantSettingsService;
    private final ServiceItemService serviceItemService;

    SettingsLinkService(
            LeadSourceService leadSourceService,
            EnquiryTypeService enquiryTypeService,
            LifecycleStageService lifecycleStageService,
            TenantSettingsService tenantSettingsService,
            ServiceItemService serviceItemService) {
        this.leadSourceService = leadSourceService;
        this.enquiryTypeService = enquiryTypeService;
        this.lifecycleStageService = lifecycleStageService;
        this.tenantSettingsService = tenantSettingsService;
        this.serviceItemService = serviceItemService;
    }

    /** Empty when the source does not exist in the tenant. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<LinkedSource> lockSource(UUID id) {
        return leadSourceService
                .lockForLink(id)
                .map(link -> new LinkedSource(
                        link.thirdParty(),
                        link.active(),
                        link.autoAssignTo(),
                        link.defaultEnquiryTypeId(),
                        link.platform()));
    }

    /** Empty when the enquiry type does not exist in the tenant; otherwise whether it is shown. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Boolean> lockEnquiryType(UUID id) {
        return enquiryTypeService.lockForLink(id);
    }

    /** The shown enquiry type with this name (case ignored), locked; empty when the tenant has none. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<UUID> lockShownEnquiryTypeByName(String name) {
        return enquiryTypeService.lockShownByName(name);
    }

    /** Whether the id is a customer status of the tenant. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockCustomerStage(UUID id) {
        return lifecycleStageService.lockStageOfKind(id, StageKind.CUSTOMER);
    }

    /**
     * The "new customer" status of the tenant, locked. When the settings move to another status and the
     * old one is deleted between reading and locking, the settings are read once more.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID lockNewCustomerStage() {
        for (int attempt = 0; attempt < 2; attempt++) {
            UUID stageId = tenantSettingsService.newCustomerStageId();
            if (lockCustomerStage(stageId)) {
                return stageId;
            }
        }
        throw new CrmException(ErrorCode.CONFLICT, "The new customer status of the tenant does not exist");
    }

    /**
     * The "won customer" status of the tenant, locked like lockNewCustomerStage, for the customer of a lead
     * that is won.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID lockWonCustomerStage() {
        for (int attempt = 0; attempt < 2; attempt++) {
            UUID stageId = tenantSettingsService.wonCustomerStageId();
            if (lockCustomerStage(stageId)) {
                return stageId;
            }
        }
        throw new CrmException(ErrorCode.CONFLICT, "The won customer status of the tenant does not exist");
    }

    /**
     * The first project status, where a new project starts (docs/domain-model.md, "Projects"). All project
     * statuses are locked for share, so none is deleted or reordered while the project is written.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID lockFirstProjectStage() {
        return lifecycleStageService.lockStagesOfKind(StageKind.PROJECT).stream()
                .filter(stage -> stage.getOutcome().isEmpty())
                .min(Comparator.comparingInt(stage -> stage.getPosition()))
                .map(stage -> stage.getId())
                .orElseThrow(() -> new CrmException(ErrorCode.CONFLICT, "The tenant has no open project status"));
    }

    /**
     * The project statuses of the tenant in their order, locked for share, so none is deleted or reordered
     * while a project is written to one of them.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<LinkedProjectStage> lockProjectStages() {
        return lifecycleStageService.lockStagesOfKind(StageKind.PROJECT).stream()
                .map(stage -> new LinkedProjectStage(
                        stage.getId(), stage.getPosition(), stage.getOutcome().isPresent()))
                .toList();
    }

    /**
     * The lead stages of the tenant in their order, locked for share, so none is deleted or reordered while
     * a lead is written to one of them.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<LinkedLeadStage> lockLeadStages() {
        return lifecycleStageService.lockStagesOfKind(StageKind.LEAD).stream()
                .map(stage -> new LinkedLeadStage(
                        stage.getId(),
                        stage.getPosition(),
                        stage.getOutcome().map(outcome -> LeadOutcome.valueOf(outcome.name())),
                        stage.isNeedsQuote()))
                .toList();
    }

    /**
     * Locks the services that quote lines link to, for share, and tells which are shown. An id that is not
     * a service of the tenant is missing from the result.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<UUID, Boolean> lockServices(Collection<UUID> ids) {
        return serviceItemService.lockForLines(ids);
    }

    /**
     * Takes the next free quote number with the tenant_settings row locked, the last lock of the
     * transaction (docs/architecture.md). inUse tells whether a number was already given, also to a deleted
     * quote.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public QuoteNumber takeQuoteNumber(Predicate<String> inUse) {
        TenantSettingsService.QuoteIssue issue = tenantSettingsService.takeQuoteNumber(inUse);
        return new QuoteNumber(issue.number(), issue.gstRegistered());
    }

    /** Which of the labels Returned and Resurrected the tenant shows. */
    @Transactional(readOnly = true)
    public ComebackLabels comebackLabels() {
        var settings = tenantSettingsService.getCustomerLifecycle();
        return new ComebackLabels(settings.showReturnedLabel(), settings.showResurrectedLabel());
    }

    /** The comeback labels the tenant shows. */
    public record ComebackLabels(boolean returned, boolean resurrected) {}

    /** A quote number just taken, and whether the business adds GST to it. */
    public record QuoteNumber(String number, boolean gstRegistered) {}

    /**
     * Whether records from the source need a privacy notice (IPP3A), whether it can still be chosen, the member its
     * pool enquiries go to at once (empty when they wait in the pool) and the enquiry type of a lead made from an
     * enquiry that names none, and whether it is a platform source (only those take ad leads, docs/adr/0013).
     */
    public record LinkedSource(
            boolean thirdParty,
            boolean active,
            Optional<UUID> autoAssignTo,
            Optional<UUID> defaultEnquiryTypeId,
            boolean platform) {}

    /** A lead stage; open stages have no outcome. */
    public record LinkedLeadStage(UUID id, int position, Optional<LeadOutcome> outcome, boolean needsQuote) {}

    /** A project status; the fixed Completed status is the only one with an outcome. */
    public record LinkedProjectStage(UUID id, int position, boolean completed) {}

    /** The fixed lead stages that close a lead. */
    public enum LeadOutcome {
        WON,
        LOST,
        DISQUALIFIED
    }
}
