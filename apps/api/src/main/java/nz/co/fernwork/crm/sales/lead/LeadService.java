package nz.co.fernwork.crm.sales.lead;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import nz.co.fernwork.crm.pool.spi.PoolTakeService;
import nz.co.fernwork.crm.pool.spi.PoolTakeService.EnquiryForLead;
import nz.co.fernwork.crm.pool.spi.PoolTakeService.Taken;
import nz.co.fernwork.crm.sales.customer.CustomerService;
import nz.co.fernwork.crm.sales.customer.LeadCustomer;
import nz.co.fernwork.crm.sales.customer.LeadPerson;
import nz.co.fernwork.crm.sales.customer.NewLeadCustomer;
import nz.co.fernwork.crm.sales.customer.dto.MarkPrivacyNotifiedRequest;
import nz.co.fernwork.crm.sales.lead.dto.ChangeLeadStageRequest;
import nz.co.fernwork.crm.sales.lead.dto.CreateLeadRequest;
import nz.co.fernwork.crm.sales.lead.dto.HandOverLeadRequest;
import nz.co.fernwork.crm.sales.lead.dto.LeadBoardResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadListItemResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadPersonRequest;
import nz.co.fernwork.crm.sales.lead.dto.LeadResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadResponse.LeadCustomerResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadResponse.LeadRefResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadStageHistoryResponse;
import nz.co.fernwork.crm.sales.lead.dto.UpdateLeadRequest;
import nz.co.fernwork.crm.sales.lead.dto.WinLeadRequest;
import nz.co.fernwork.crm.sales.project.ProjectService;
import nz.co.fernwork.crm.sales.spi.HandOverListener;
import nz.co.fernwork.crm.sales.spi.LeadDeletionListener;
import nz.co.fernwork.crm.sales.spi.LeadFromConversationListener;
import nz.co.fernwork.crm.sales.spi.LeadFromPoolListener;
import nz.co.fernwork.crm.sales.spi.LeadFromPoolListener.NewLead;
import nz.co.fernwork.crm.sales.spi.LeadWonListener;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.ComebackLabels;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.HandOverScope;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.SortDirection;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService.ActiveMember;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adds and changes leads of the current tenant, within the member's access scope. Locks follow
 * docs/architecture.md: the customer, then the lead, then the owner's membership, then the settings rows.
 */
@Service
public class LeadService {

    /** How far back the Won column of the board goes. */
    static final Duration WON_ON_BOARD = Duration.ofDays(30);

    private final LeadRepository leadRepository;
    private final LeadStageHistoryRepository leadStageHistoryRepository;
    private final LeadQueries leadQueries;
    private final LeadComebacks leadComebacks;
    private final CustomerService customerService;
    private final SettingsLinkService settingsLinkService;
    private final MemberLookupService memberLookupService;
    private final List<LeadDeletionListener> leadDeletionListeners;
    private final List<LeadWonListener> leadWonListeners;
    private final List<HandOverListener> handOverListeners;
    private final List<LeadFromPoolListener> leadFromPoolListeners;
    private final List<LeadFromConversationListener> leadFromConversationListeners;
    private final ProjectService projectService;
    private final PoolTakeService poolTakeService;
    private final AuditLogService auditLogService;
    private final CurrentUser currentUser;
    private final Clock clock;

    LeadService(
            LeadRepository leadRepository,
            LeadStageHistoryRepository leadStageHistoryRepository,
            LeadQueries leadQueries,
            LeadComebacks leadComebacks,
            CustomerService customerService,
            SettingsLinkService settingsLinkService,
            MemberLookupService memberLookupService,
            List<LeadDeletionListener> leadDeletionListeners,
            List<LeadWonListener> leadWonListeners,
            List<HandOverListener> handOverListeners,
            List<LeadFromPoolListener> leadFromPoolListeners,
            List<LeadFromConversationListener> leadFromConversationListeners,
            ProjectService projectService,
            PoolTakeService poolTakeService,
            AuditLogService auditLogService,
            CurrentUser currentUser,
            Clock clock) {
        this.leadRepository = leadRepository;
        this.leadStageHistoryRepository = leadStageHistoryRepository;
        this.leadQueries = leadQueries;
        this.leadComebacks = leadComebacks;
        this.customerService = customerService;
        this.settingsLinkService = settingsLinkService;
        this.memberLookupService = memberLookupService;
        this.leadDeletionListeners = leadDeletionListeners;
        this.leadWonListeners = leadWonListeners;
        this.handOverListeners = handOverListeners;
        this.leadFromPoolListeners = leadFromPoolListeners;
        this.leadFromConversationListeners = leadFromConversationListeners;
        this.projectService = projectService;
        this.poolTakeService = poolTakeService;
        this.auditLogService = auditLogService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<LeadListItemResponse> list(
            LeadListFilter filter, LeadSort sort, SortDirection direction, PageParams page) {
        currentUser.requireMember();
        return leadQueries.list(filter, sort, direction, page);
    }

    @Transactional(readOnly = true)
    public LeadBoardResponse board(LeadListFilter filter) {
        currentUser.requireMember();
        return leadQueries.board(filter, clock.instant().minus(WON_ON_BOARD));
    }

    @Transactional(readOnly = true)
    public LeadResponse get(UUID id) {
        currentUser.requireMember();
        LeadRow row = leadQueries.find(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        return response(row);
    }

    @Transactional(readOnly = true)
    public PageResponse<LeadStageHistoryResponse> history(UUID id, PageParams page) {
        currentUser.requireMember();
        leadQueries.find(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        return leadQueries.history(id, page);
    }

    /**
     * A new lead at the first open stage, for a chosen customer or a person (matched to a known customer or
     * added as a new one). The first lead of an Enquiry only customer gives it the lead's owner. Writes the
     * first row of the stage history.
     */
    @Transactional
    public LeadResponse create(CreateLeadRequest request) {
        currentUser.requireMember();
        return createLead(request, false);
    }

    /**
     * Claims an open pool enquiry in one click (docs/domain-model.md, "Pool"): a lead of the member, for the person
     * matched to a known customer or added, named after the enquiry's detail, with the enquiry's or the source's
     * enquiry type, or none when neither names one. CONFLICT when a colleague was first.
     */
    @Transactional
    public LeadResponse claimFromPool(UUID enquiryId) {
        return createLead(fromPool(enquiryId, false), false);
    }

    /**
     * Automatic assignment, run as the member the source assigns to (sales.lead.AutoAssignPoolEnquiryArrivedListener).
     * Empty, and nothing written, when the member has paused new enquiries.
     */
    @Transactional
    public Optional<UUID> assignFromPool(UUID enquiryId) {
        CurrentMember member = currentUser.requireMember();
        boolean accepting = memberLookupService
                .lockActiveMember(member.userId())
                .map(ActiveMember::acceptingWork)
                .orElse(false);
        if (!accepting) {
            return Optional.empty();
        }
        UUID leadId = createLead(fromPool(enquiryId, true), true).id();
        // Written now: the acting member is unbound before the commit (tenancy.spi.ActingMemberService)
        leadRepository.flush();
        return Optional.of(leadId);
    }

    private CreateLeadRequest fromPool(UUID enquiryId, boolean automatic) {
        CurrentMember member = currentUser.requireMember();
        EnquiryForLead enquiry = poolTakeService.forLead(enquiryId, automatic);
        LeadPersonRequest person = new LeadPersonRequest(
                enquiry.personName(), enquiry.companyName(), Optional.empty(), enquiry.phone(), enquiry.email());
        return new CreateLeadRequest(
                enquiry.leadName(),
                enquiry.enquiryTypeId(),
                enquiry.message().map(text -> text.length() > 4000 ? text.substring(0, 4000) : text),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.of(person),
                Optional.of(enquiry.sourceId()),
                enquiry.sourceDetail(),
                member.userId(),
                Optional.of(enquiryId),
                Optional.empty());
    }

    private LeadResponse createLead(CreateLeadRequest request, boolean automatic) {
        if (isPresent(request.customerId()) == isPresent(request.person())) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "Send either customerId or person");
        }
        Optional<UUID> conversationId = Objects.requireNonNullElse(request.conversationId(), Optional.empty());
        if (conversationId.isPresent() && isPresent(request.poolEnquiryId())) {
            throw new CrmException(
                    ErrorCode.VALIDATION_FAILED, "A pool enquiry brings its own conversation; send one of the two");
        }
        // Both optional (docs/adr/0012-optional-source-and-enquiry-type.md)
        Optional<UUID> enquiryTypeId = Objects.requireNonNullElse(request.enquiryTypeId(), Optional.empty());
        Optional<UUID> sourceId = Objects.requireNonNullElse(request.sourceId(), Optional.empty());
        Optional<String> sourceDetail = clean(request.sourceDetail());
        Optional<LeadPerson> person = Objects.requireNonNullElse(request.person(), Optional.<LeadPersonRequest>empty())
                .map(given -> new LeadPerson(
                        given.name().strip(),
                        clean(given.companyName()),
                        clean(given.jobTitle()),
                        clean(given.phone()),
                        clean(given.email())));
        LeadCustomer customer = customerService.customerForNewLead(new NewLeadCustomer(
                Objects.requireNonNullElse(request.customerId(), Optional.empty()),
                person,
                sourceId,
                sourceDetail,
                enquiryTypeId,
                request.ownerId()));
        LeadPipeline pipeline = LeadPipeline.of(settingsLinkService.lockLeadStages());
        Lead lead = Lead.create(
                customer.customerId(),
                job(
                        request.name(),
                        enquiryTypeId,
                        request.description(),
                        request.siteAddress(),
                        request.wantedDate(),
                        request.expectedCloseDate()),
                customer.person(),
                sourceId,
                sourceDetail,
                customer.thirdPartySource(),
                customer.ownerId(),
                customer.ownerTeamId(),
                pipeline);
        leadRepository.save(lead);
        leadStageHistoryRepository.save(lead.creationHistory(clock.instant()));
        leadRepository.flush();
        NewLead newLead = new NewLead(
                customer.customerId(),
                lead.getId(),
                request.name().strip(),
                customer.ownerId(),
                customer.ownerTeamId());
        // The pool row is locked after the lead is written (docs/architecture.md, "Records of one customer")
        Objects.requireNonNullElse(request.poolEnquiryId(), Optional.<UUID>empty())
                .ifPresent(enquiryId -> {
                    UUID enquirySource = sourceId.orElseThrow(() -> new CrmException(
                            ErrorCode.VALIDATION_FAILED, "A lead from the pool keeps the source of the enquiry"));
                    Taken taken = poolTakeService.take(enquiryId, enquirySource, lead.getId(), automatic);
                    customerService.recordFormConsent(customer.customerId(), taken.consentEmail(), taken.consentSms());
                    // The conversation of platform mail is linked after the enquiry, like every row added to a lead
                    leadFromPoolListeners.forEach(
                            listener -> listener.leadFromPool(newLead, taken.conversationId(), automatic));
                });
        conversationId.ifPresent(
                id -> leadFromConversationListeners.forEach(listener -> listener.leadFromConversation(newLead, id)));
        // The creator may give the lead to a colleague outside their own scope
        return response(leadQueries.findAfterOwnerChange(lead.getId()));
    }

    /**
     * The job details of an open lead. A hidden enquiry type may stay, but cannot be chosen anew; without one the
     * lead has no type.
     */
    @Transactional
    public LeadResponse update(UUID id, UpdateLeadRequest request) {
        currentUser.requireMember();
        Lead lead = findAndLock(id);
        lead.checkVersion(request.version());
        Optional<UUID> enquiryTypeId = Objects.requireNonNullElse(request.enquiryTypeId(), Optional.empty());
        if (enquiryTypeId.isPresent()) {
            Optional<Boolean> shown = settingsLinkService.lockEnquiryType(enquiryTypeId.get());
            boolean kept = lead.getEnquiryTypeId().equals(enquiryTypeId);
            if (shown.isEmpty() || (!shown.get() && !kept)) {
                throw new CrmException(ErrorCode.VALIDATION_FAILED, "Not a shown enquiry type of the tenant");
            }
        }
        lead.change(job(
                request.name(),
                enquiryTypeId,
                request.description(),
                request.siteAddress(),
                request.wantedDate(),
                request.expectedCloseDate()));
        leadRepository.flush();
        return get(id);
    }

    /** A normal move: the next stage, or closing as Lost or Disqualified with a reason. */
    @Transactional
    public LeadResponse changeStage(UUID id, ChangeLeadStageRequest request) {
        currentUser.requireMember();
        Lead lead = lockWithCustomer(id);
        lead.checkVersion(request.version());
        LeadPipeline pipeline = LeadPipeline.of(settingsLinkService.lockLeadStages());
        LeadStageHistory history = lead.moveTo(pipeline, request.stageId(), clean(request.reason()), clock.instant());
        leadStageHistoryRepository.save(history);
        leadRepository.flush();
        return get(id);
    }

    /**
     * Wins an open lead in one transaction (docs/domain-model.md, "Winning"): the agreed amount and the stage
     * Won, the project for the lead's owner, the customer's "won customer" status, and the lead's quotes
     * (later also activities, tasks, meetings and files) linked to the project. Locks: the customer, the
     * lead, the owner's membership, then the stages, enquiry type and won customer status (for share).
     */
    @Transactional
    public LeadResponse win(UUID id, WinLeadRequest request) {
        currentUser.requireMember();
        boolean customerExists = customerService.lockForLeadChange(findCustomerId(id));
        Lead lead = findAndLock(id);
        lead.checkVersion(request.version());
        if (lead.isClosed()) {
            throw new CrmException(ErrorCode.LEAD_CLOSED);
        }
        if (!customerExists) {
            throw new CrmException(ErrorCode.CONFLICT, "The customer of the lead was deleted");
        }
        ActiveMember owner = lead.getOwnerId()
                .flatMap(memberLookupService::lockActiveMember)
                .orElseThrow(() -> new CrmException(ErrorCode.CONFLICT, "The owner of the lead is not active"));
        winLocked(
                lead,
                owner,
                request.amount(),
                request.projectName().strip(),
                Objects.requireNonNullElse(request.dueDate(), Optional.empty()),
                Optional.empty());
        return get(id);
    }

    /**
     * A customer accepted the newest quote of a lead online (docs/adr/0010-delivery-wrap-up.md): wins the lead
     * with the quote's total excluding GST and the lead's name as the project's name, for the lead's owner, who
     * must be the member this runs as. False, and nothing changed, when the lead is already closed, the owner
     * is not active, or the quote is no longer the lead's newest (asked after the lead is locked, so no newer
     * quote can be sent meanwhile). Same locks as win.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean winForAcceptedQuote(UUID id, BigDecimal totalExclGst, BooleanSupplier quoteIsNewest) {
        boolean customerExists = customerService.lockForLeadChange(findCustomerId(id));
        Lead lead = findAndLock(id);
        if (lead.isClosed() || !customerExists || !quoteIsNewest.getAsBoolean()) {
            return false;
        }
        Optional<ActiveMember> owner = lead.getOwnerId().flatMap(memberLookupService::lockActiveMember);
        if (owner.isEmpty()) {
            return false;
        }
        winLocked(
                lead,
                owner.get(),
                totalExclGst,
                lead.getName(),
                Optional.empty(),
                Optional.of("Quote accepted online"));
        return true;
    }

    /** The part of winning after the checks: stage, project, customer status and the linked records. */
    private void winLocked(
            Lead lead,
            ActiveMember owner,
            BigDecimal amount,
            String projectName,
            Optional<LocalDate> dueDate,
            Optional<String> note) {
        LeadPipeline pipeline = LeadPipeline.of(settingsLinkService.lockLeadStages());
        leadStageHistoryRepository.save(lead.win(pipeline, amount, note, clock.instant()));
        leadRepository.flush();
        UUID projectId = projectService.createForWonLead(lead.wonLead(projectName, dueDate, owner.teamId()));
        customerService.markLeadWon(lead.getCustomerId());
        leadWonListeners.forEach(listener -> listener.leadWon(lead.getId(), projectId));
    }

    /**
     * A correction to any other stage, also reopening a closed lead; needs the role switch "correct" and
     * goes to the audit log. Reopening needs the customer to exist still.
     */
    @Transactional
    public LeadResponse correctStage(UUID id, ChangeLeadStageRequest request) {
        CurrentMember member = currentUser.requireMember();
        if (!member.may(Permission.CORRECT_STAGE)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        boolean customerExists = customerService.lockForLeadChange(findCustomerId(id));
        Lead lead = findAndLock(id);
        lead.checkVersion(request.version());
        LeadPipeline pipeline = LeadPipeline.of(settingsLinkService.lockLeadStages());
        LeadStageHistory history = lead.correct(pipeline, request.stageId(), clean(request.reason()), clock.instant());
        if (!lead.isClosed() && !customerExists) {
            throw new CrmException(ErrorCode.CONFLICT, "The customer of the lead was deleted");
        }
        leadStageHistoryRepository.save(history);
        auditLogService.recordStageCorrection(member.userId(), id);
        leadRepository.flush();
        return get(id);
    }

    /**
     * Gives an open lead to another member within the role's "hand over to" reach; owner and team move
     * together. Locks: the lead, then the new owner's membership (docs/architecture.md).
     */
    @Transactional
    public LeadResponse handOver(UUID id, HandOverLeadRequest request) {
        CurrentMember member = currentUser.requireMember();
        if (!member.admin() && member.handOverScope() == HandOverScope.NONE) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        Lead lead = findAndLock(id);
        lead.checkVersion(request.version());
        ActiveMember owner = memberLookupService
                .lockActiveMember(request.toUserId())
                .orElseThrow(() -> new CrmException(ErrorCode.VALIDATION_FAILED, "Not an active member"));
        if (!member.mayHandOverTo(owner.userId(), owner.teamId())) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        Optional<UUID> oldOwnerId = lead.getOwnerId();
        lead.handOver(owner.userId(), owner.teamId());
        leadRepository.flush();
        Optional<String> note = Objects.requireNonNullElse(request.note(), Optional.<String>empty())
                .map(String::strip)
                .filter(text -> !text.isEmpty());
        handOverListeners.forEach(listener -> listener.handedOver(
                lead.getCustomerId(),
                Optional.of(id),
                Optional.empty(),
                oldOwnerId,
                owner.userId(),
                owner.teamId(),
                note,
                true));
        // The new owner may be outside the scope of the member who handed it over
        return response(leadQueries.findAfterOwnerChange(id));
    }

    /**
     * Soft-deletes a lead that is not won, with its stage history and, through the listeners, its other
     * rows, all with the same deletedAt. Needs the role switch "delete"; written to the audit log.
     */
    @Transactional
    public void delete(UUID id) {
        CurrentMember member = currentUser.requireMember();
        if (!member.may(Permission.DELETE_RECORDS)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        Lead lead = lockWithCustomer(id);
        LeadPipeline pipeline = LeadPipeline.of(settingsLinkService.lockLeadStages());
        Instant now = clock.instant();
        lead.delete(pipeline, now);
        leadRepository.flush();
        leadStageHistoryRepository.deleteForLead(member.tenantId(), id, now);
        leadDeletionListeners.forEach(listener -> listener.leadDeleted(id, now));
        auditLogService.recordDelete(member.userId(), "leads", id);
    }

    /**
     * The person of the lead has been told (IPP3A): the lead, its customer and the customer's other
     * pending leads are marked, whoever owns them (docs/domain-model.md, "Privacy notice").
     */
    @Transactional
    public LeadResponse markPrivacyNotified(UUID id, MarkPrivacyNotifiedRequest request) {
        currentUser.requireMember();
        Lead lead = lockWithCustomer(id);
        lead.checkVersion(request.version());
        if (!lead.isPrivacyNoticePending()) {
            throw new CrmException(ErrorCode.CONFLICT, "No privacy notice is pending");
        }
        customerService.markPersonNotified(lead.getCustomerId());
        return get(id);
    }

    /**
     * The lead locked after its customer (docs/architecture.md, "Records of one customer"), so its stage
     * cannot change while the customer is deleted or a quote is added. The customer of a closed lead may
     * have been deleted; then only the lead is locked.
     */
    private Lead lockWithCustomer(UUID id) {
        customerService.lockForLeadChange(findCustomerId(id));
        return findAndLock(id);
    }

    private UUID findCustomerId(UUID id) {
        return leadRepository.findCustomerId(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    private Lead findAndLock(UUID id) {
        return leadRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    private LeadResponse response(LeadRow row) {
        Optional<LeadCustomerResponse> customer = customerService
                .linkOfLead(row.customerId())
                .map(link -> new LeadCustomerResponse(link.id(), link.name(), link.mayOpen()));
        Optional<LeadRefResponse> project =
                projectService.findForLead(row.id()).map(link -> new LeadRefResponse(link.id(), link.name()));
        ComebackLabels labels = settingsLinkService.comebackLabels();
        Optional<LeadComeback> comeback = leadComebacks.of(
                currentUser.requireMember().tenantId(),
                row.id(),
                row.customerId(),
                row.createdAt(),
                labels.returned(),
                labels.resurrected());
        return LeadQueries.toResponse(row, customer, project, comeback);
    }

    private static LeadJob job(
            String name,
            Optional<UUID> enquiryTypeId,
            Optional<String> description,
            Optional<String> siteAddress,
            Optional<LocalDate> wantedDate,
            Optional<LocalDate> expectedCloseDate) {
        return new LeadJob(
                name.strip(),
                enquiryTypeId,
                clean(description),
                clean(siteAddress),
                Objects.requireNonNullElse(wantedDate, Optional.empty()),
                Objects.requireNonNullElse(expectedCloseDate, Optional.empty()));
    }

    private static boolean isPresent(Optional<?> value) {
        return value != null && value.isPresent();
    }

    /** Stripped; blank or left out is empty. */
    private static Optional<String> clean(Optional<String> value) {
        return Objects.requireNonNullElse(value, Optional.<String>empty())
                .map(String::strip)
                .filter(text -> !text.isEmpty());
    }
}
