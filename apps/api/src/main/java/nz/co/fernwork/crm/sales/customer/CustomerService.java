package nz.co.fernwork.crm.sales.customer;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.dto.ChangeCustomerStageRequest;
import nz.co.fernwork.crm.sales.customer.dto.ConsentChangeResponse;
import nz.co.fernwork.crm.sales.customer.dto.CreateCustomerRequest;
import nz.co.fernwork.crm.sales.customer.dto.CustomerListItemResponse;
import nz.co.fernwork.crm.sales.customer.dto.CustomerMatchResponse;
import nz.co.fernwork.crm.sales.customer.dto.CustomerMatchResponse.MatchedCustomerResponse;
import nz.co.fernwork.crm.sales.customer.dto.CustomerResponse;
import nz.co.fernwork.crm.sales.customer.dto.HandOverCustomerRequest;
import nz.co.fernwork.crm.sales.customer.dto.MarkPrivacyNotifiedRequest;
import nz.co.fernwork.crm.sales.customer.dto.RecordConsentRequest;
import nz.co.fernwork.crm.sales.customer.dto.UpdateCustomerRequest;
import nz.co.fernwork.crm.sales.lead.CustomerLeadsService;
import nz.co.fernwork.crm.sales.spi.CustomerDeletionListener;
import nz.co.fernwork.crm.sales.spi.CustomerMarketingService.EmailContact;
import nz.co.fernwork.crm.sales.spi.HandOverListener;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.LinkedSource;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.persistence.TenantContext;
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
 * Adds and changes customers of the current tenant. Every member works within their access scope;
 * Enquiry only customers are open to all. Locks follow docs/architecture.md: the customer first, then
 * the settings rows it links to.
 */
@Service
public class CustomerService {

    private final CustomerRepository customerRepository;
    private final CustomerQueries customerQueries;
    private final CustomerEmails customerEmails;
    private final MarketingConsentChangeRepository marketingConsentChangeRepository;
    private final CustomerMatches customerMatches;
    private final SettingsLinkService settingsLinkService;
    private final MemberLookupService memberLookupService;
    private final CustomerWork customerWork;
    private final CustomerLeadsService customerLeadsService;
    private final List<CustomerDeletionListener> customerDeletionListeners;
    private final List<HandOverListener> handOverListeners;
    private final AuditLogService auditLogService;
    private final CurrentUser currentUser;
    private final Clock clock;

    CustomerService(
            CustomerRepository customerRepository,
            CustomerQueries customerQueries,
            CustomerEmails customerEmails,
            MarketingConsentChangeRepository marketingConsentChangeRepository,
            CustomerMatches customerMatches,
            SettingsLinkService settingsLinkService,
            MemberLookupService memberLookupService,
            CustomerWork customerWork,
            CustomerLeadsService customerLeadsService,
            List<CustomerDeletionListener> customerDeletionListeners,
            List<HandOverListener> handOverListeners,
            AuditLogService auditLogService,
            CurrentUser currentUser,
            Clock clock) {
        this.customerRepository = customerRepository;
        this.customerQueries = customerQueries;
        this.customerEmails = customerEmails;
        this.marketingConsentChangeRepository = marketingConsentChangeRepository;
        this.customerMatches = customerMatches;
        this.settingsLinkService = settingsLinkService;
        this.memberLookupService = memberLookupService;
        this.customerWork = customerWork;
        this.customerLeadsService = customerLeadsService;
        this.customerDeletionListeners = customerDeletionListeners;
        this.handOverListeners = handOverListeners;
        this.auditLogService = auditLogService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<CustomerListItemResponse> list(
            CustomerListFilter filter, CustomerSort sort, SortDirection direction, PageParams page) {
        currentUser.requireMember();
        return customerQueries.list(filter, sort, direction, page);
    }

    @Transactional(readOnly = true)
    public CustomerResponse get(UUID id) {
        currentUser.requireMember();
        return customerQueries.find(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    /**
     * With an owner the customer gets the tenant's "new customer" status; without one it is Enquiry only.
     * A source collected by somebody else makes the privacy notice pending (IPP3A).
     */
    @Transactional
    public CustomerResponse create(CreateCustomerRequest request) {
        CurrentMember member = currentUser.requireMember();
        // The owner's membership is locked before the settings rows (docs/architecture.md, lock order)
        Optional<ActiveMember> owner = request.ownerId().map(ownerId -> lockOwner(member, ownerId));
        CustomerDetails details = details(
                request.name(),
                request.companyName(),
                request.jobTitle(),
                request.phone(),
                request.email(),
                request.addressLine1(),
                request.addressLine2(),
                request.suburb(),
                request.city(),
                request.postcode(),
                request.enquiryTypeId(),
                request.remark());
        checkEmailFree(member, details, Optional.empty());

        Optional<UUID> sourceId = Objects.requireNonNullElse(request.sourceId(), Optional.empty());
        Optional<LinkedSource> source = sourceId.map(this::lockShownSource);
        details.enquiryTypeId().ifPresent(this::lockShownEnquiryType);
        Customer customer = Customer.create(
                details,
                sourceId,
                clean(request.sourceDetail()),
                source.map(LinkedSource::thirdParty).orElse(false));
        owner.ifPresent(chosen ->
                customer.takeFirstOwner(chosen.userId(), chosen.teamId(), settingsLinkService.lockNewCustomerStage()));
        customerRepository.save(customer);
        customerRepository.flush();
        // The creator may give the customer to a colleague outside their own scope
        return customerQueries.findAfterOwnerChange(customer.getId());
    }

    /**
     * Gives the customer to another member within the role's "hand over to" reach; owner and team move
     * together. An Enquiry only customer gets the tenant's "new customer" status with its first owner.
     * With moveOpenLeads the open leads of the old owner on this customer move along. Locks: customer, its
     * leads, then the new owner's membership, then the status (docs/architecture.md).
     */
    @Transactional
    public CustomerResponse handOver(UUID id, HandOverCustomerRequest request) {
        CurrentMember member = currentUser.requireMember();
        if (!member.admin() && member.handOverScope() == HandOverScope.NONE) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        Customer customer = findAndLock(id);
        customer.checkVersion(request.version());
        // Leads of the old owner, which can be outside the member's scope: a reviewed exception
        List<UUID> leadIds = Objects.requireNonNullElse(request.moveOpenLeads(), Optional.<Boolean>empty())
                                .orElse(false)
                        && !customer.isEnquiryOnly()
                ? customerLeadsService.lockOpenLeadsOf(
                        member.tenantId(), id, customer.getOwnerId().orElseThrow())
                : List.of();
        ActiveMember owner = memberLookupService
                .lockActiveMember(request.toUserId())
                .orElseThrow(() -> new CrmException(ErrorCode.VALIDATION_FAILED, "Not an active member"));
        if (!member.mayHandOverTo(owner.userId(), owner.teamId())) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        Optional<UUID> oldOwnerId = customer.getOwnerId();
        if (customer.isEnquiryOnly()) {
            customer.takeFirstOwner(owner.userId(), owner.teamId(), settingsLinkService.lockNewCustomerStage());
        } else {
            customer.handOver(owner.userId(), owner.teamId());
        }
        customerRepository.flush();
        customerLeadsService.handOver(member.tenantId(), leadIds, owner.userId(), owner.teamId(), clock.instant());
        Optional<String> note = Objects.requireNonNullElse(request.note(), Optional.<String>empty())
                .map(String::strip)
                .filter(text -> !text.isEmpty());
        handOverListeners.forEach(listener -> {
            listener.handedOver(
                    id, Optional.empty(), Optional.empty(), oldOwnerId, owner.userId(), owner.teamId(), note, true);
            // The leads that moved along only move their open work; the note is on the customer
            leadIds.forEach(leadId -> listener.handedOver(
                    id,
                    Optional.of(leadId),
                    Optional.empty(),
                    oldOwnerId,
                    owner.userId(),
                    owner.teamId(),
                    Optional.empty(),
                    false));
        });
        // The new owner may be outside the scope of the member who handed it over
        return customerQueries.findAfterOwnerChange(id);
    }

    /**
     * Soft-deletes the customer with its projects and, through the listeners, its other rows that do not
     * belong to a lead. Refused while it has open leads or unfinished projects, also those of colleagues.
     * Closed leads stay for the history. Needs the role switch "delete"; written to the audit log.
     */
    @Transactional
    public void delete(UUID id) {
        CurrentMember member = currentUser.requireMember();
        if (!member.may(Permission.DELETE_RECORDS)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        Customer customer = findAndLock(id);
        Instant now = clock.instant();
        customer.delete(
                customerLeadsService.hasOpenLeads(member.tenantId(), id)
                        || customerWork.hasUnfinishedProjects(member.tenantId(), id),
                now);
        customerRepository.flush();
        customerWork.deleteProjects(member.tenantId(), id, now);
        customerDeletionListeners.forEach(listener -> listener.customerDeleted(id, now));
        auditLogService.recordDelete(member.userId(), "customers", id);
    }

    /**
     * The customer a new lead belongs to, locked, and the lead's owner, checked against the role's "create
     * for" reach and locked. A chosen customer must be within the scope; a person is matched to a known
     * customer of anybody, or becomes a new customer with the lead's owner, source and enquiry type. Locks
     * the source and enquiry type too. Lock order: customer, owner's membership, settings rows
     * (docs/architecture.md); the caller locks the lead stages after this.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public LeadCustomer customerForNewLead(NewLeadCustomer request) {
        CurrentMember member = currentUser.requireMember();
        Optional<Customer> known;
        LeadPerson person;
        if (request.customerId().isPresent()) {
            Customer chosen = findAndLock(request.customerId().get());
            known = Optional.of(chosen);
            person = chosen.person();
        } else {
            person = request.person()
                    .orElseThrow(() -> new CrmException(ErrorCode.VALIDATION_FAILED, "Choose a customer or a person"));
            known = customerMatches
                    .find(member.tenantId(), person.email(), person.phone())
                    .map(id -> customerRepository
                            .findAndLockIgnoringScope(member.tenantId(), id)
                            .orElseThrow(() -> new CrmException(ErrorCode.CONCURRENCY_CONFLICT)));
        }
        ActiveMember owner = lockOwner(member, request.ownerId());
        // Without a source the data counts as given by the person: no privacy notice
        boolean thirdParty = request.sourceId()
                .map(this::lockShownSource)
                .map(LinkedSource::thirdParty)
                .orElse(false);
        request.enquiryTypeId().ifPresent(this::lockShownEnquiryType);

        Customer customer;
        if (known.isPresent()) {
            customer = known.get();
            customer.takeNewLead(
                    owner.userId(),
                    owner.teamId(),
                    person.companyName(),
                    thirdParty,
                    settingsLinkService::lockNewCustomerStage);
        } else {
            CustomerDetails details = new CustomerDetails(
                    person.name(),
                    person.companyName(),
                    person.jobTitle(),
                    person.phone(),
                    person.email(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    request.enquiryTypeId(),
                    Optional.empty());
            customer = Customer.create(details, request.sourceId(), request.sourceDetail(), thirdParty);
            customer.takeFirstOwner(owner.userId(), owner.teamId(), settingsLinkService.lockNewCustomerStage());
            customerRepository.save(customer);
        }
        customerRepository.flush();
        return new LeadCustomer(customer.getId(), person, owner.userId(), owner.teamId(), thirdParty);
    }

    /**
     * Locks the customer of a lead before the lead changes, whoever owns the customer (docs/architecture.md,
     * "Records of one customer"). False when the customer was deleted.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockForLeadChange(UUID customerId) {
        CurrentMember member = currentUser.requireMember();
        return customerRepository
                .findAndLockIgnoringScope(member.tenantId(), customerId)
                .isPresent();
    }

    /** The customer of a lead: its name, also when it belongs to a colleague, and whether the member may open it. */
    @Transactional(readOnly = true)
    public Optional<CustomerLink> linkOfLead(UUID customerId) {
        CurrentMember member = currentUser.requireMember();
        return customerMatches
                .name(member.tenantId(), customerId)
                .map(name -> new CustomerLink(
                        customerId, name, customerQueries.find(customerId).isPresent()));
    }

    /** The owner of a customer the member may open, for deciding who else may open it. Empty otherwise. */
    @Transactional(readOnly = true)
    public Optional<CustomerOwner> ownerOf(UUID customerId) {
        return customerQueries
                .find(customerId)
                .map(customer -> new CustomerOwner(
                        customer.name(),
                        customer.owner().map(CustomerResponse.CustomerRefResponse::id),
                        customer.team().map(CustomerResponse.CustomerRefResponse::id)));
    }

    /** Who owns a customer, and the team that comes with the owner; both empty for an Enquiry only customer. */
    public record CustomerOwner(String name, Optional<UUID> ownerId, Optional<UUID> teamId) {}

    /** The known customer a new lead with this email or phone would belong to. */
    @Transactional(readOnly = true)
    public CustomerMatchResponse findMatch(Optional<String> email, Optional<String> phone) {
        CurrentMember member = currentUser.requireMember();
        Optional<UUID> id = customerMatches.find(member.tenantId(), clean(email), clean(phone));
        return new CustomerMatchResponse(id.flatMap(customerId -> {
            Optional<CustomerResponse> visible = customerQueries.find(customerId);
            if (visible.isPresent()) {
                return Optional.of(new MatchedCustomerResponse(
                        customerId, visible.get().name(), visible.get().companyName(), true));
            }
            return customerMatches
                    .name(member.tenantId(), customerId)
                    .map(name -> new MatchedCustomerResponse(customerId, name, Optional.empty(), false));
        }));
    }

    /**
     * The person of a lead has been told (IPP3A): the lead's customer, whoever owns it, and all its pending
     * leads are marked. A customer that was deleted is skipped; its leads are still marked.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void markPersonNotified(UUID customerId) {
        CurrentMember member = currentUser.requireMember();
        Instant now = clock.instant();
        customerRepository
                .findAndLockIgnoringScope(member.tenantId(), customerId)
                .filter(customer -> customer.isPrivacyNoticePending())
                .ifPresent(customer -> customer.markPrivacyNotified(now));
        customerRepository.flush();
        customerLeadsService.markPrivacyNotified(member.tenantId(), customerId, now);
    }

    /**
     * A lead of the customer was won: the customer moves to the "won customer" status, whoever owns it
     * (docs/architecture.md, reviewed exceptions). The caller locked the customer first, then the lead; the
     * won status is locked for share here.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void markLeadWon(UUID customerId) {
        CurrentMember member = currentUser.requireMember();
        Customer customer = customerRepository
                .findAndLockIgnoringScope(member.tenantId(), customerId)
                .orElseThrow(() -> new CrmException(ErrorCode.CONFLICT, "The customer of the lead was deleted"));
        customer.leadWon(settingsLinkService.lockWonCustomerStage());
        customerRepository.flush();
    }

    /**
     * The customer a project on its own is for, locked, within the member's scope, and the project's owner:
     * the owner of the customer, whoever creates the project. An Enquiry only customer has none, so the
     * creator chooses one within the role's "create for" reach, who becomes the customer's first owner with
     * the "new customer" status. Lock order: customer, owner's membership, settings rows
     * (docs/architecture.md); the caller locks the project statuses after this.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public ProjectCustomer customerForNewProject(UUID customerId, Optional<UUID> chosenOwnerId) {
        CurrentMember member = currentUser.requireMember();
        Customer customer = findAndLock(customerId);
        if (customer.isEnquiryOnly()) {
            UUID ownerId = chosenOwnerId.orElseThrow(
                    () -> new CrmException(ErrorCode.VALIDATION_FAILED, "An Enquiry only customer needs an owner"));
            ActiveMember owner = lockOwner(member, ownerId);
            customer.takeFirstOwner(owner.userId(), owner.teamId(), settingsLinkService.lockNewCustomerStage());
            customerRepository.flush();
            return new ProjectCustomer(customerId, owner.userId(), owner.teamId());
        }
        if (chosenOwnerId.isPresent()) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The project belongs to the owner of its customer");
        }
        ActiveMember owner = memberLookupService
                .lockActiveMember(customer.getOwnerId().orElseThrow())
                .orElseThrow(() -> new CrmException(ErrorCode.CONFLICT, "The owner of the customer is not active"));
        return new ProjectCustomer(customerId, owner.userId(), owner.teamId());
    }

    /** The names of customers, also those the member may not open (a project can belong to a colleague's customer). */
    @Transactional(readOnly = true)
    public Map<UUID, String> namesOf(Collection<UUID> customerIds) {
        return customerMatches.names(currentUser.requireMember().tenantId(), customerIds);
    }

    /** The name of a customer of a given tenant, for a background job that has no member. Empty when deleted. */
    @Transactional(readOnly = true)
    public Optional<String> nameIn(UUID tenantId, UUID customerId) {
        return customerMatches.name(tenantId, customerId);
    }

    /** The customer of a new project with the owner the project gets. */
    public record ProjectCustomer(UUID customerId, UUID ownerId, Optional<UUID> ownerTeamId) {}

    /**
     * Ids of customers whose name contains the text, also those the member may not open, so a project of a
     * colleague's customer is found by the name shown on it. Capped, because it only narrows a project search.
     */
    @Transactional(readOnly = true)
    public List<UUID> idsByName(String text) {
        return customerMatches.idsByName(currentUser.requireMember().tenantId(), text, 500);
    }

    /** A customer a lead links to; mayOpen false when it is outside the member's scope. */
    public record CustomerLink(UUID id, String name, boolean mayOpen) {}

    private LinkedSource lockShownSource(UUID sourceId) {
        return settingsLinkService
                .lockSource(sourceId)
                .filter(LinkedSource::active)
                .orElseThrow(() -> new CrmException(ErrorCode.VALIDATION_FAILED, "Not a shown source of the tenant"));
    }

    /** A hidden enquiry type may stay on a customer that has it, but cannot be chosen anew. */
    @Transactional
    public CustomerResponse update(UUID id, UpdateCustomerRequest request) {
        CurrentMember member = currentUser.requireMember();
        Customer customer = findAndLock(id);
        customer.checkVersion(request.version());
        CustomerDetails details = details(
                request.name(),
                request.companyName(),
                request.jobTitle(),
                request.phone(),
                request.email(),
                request.addressLine1(),
                request.addressLine2(),
                request.suburb(),
                request.city(),
                request.postcode(),
                request.enquiryTypeId(),
                request.remark());
        checkEmailFree(member, details, Optional.of(id));
        details.enquiryTypeId().ifPresent(enquiryTypeId -> {
            if (customer.getEnquiryTypeId().equals(Optional.of(enquiryTypeId))) {
                settingsLinkService
                        .lockEnquiryType(enquiryTypeId)
                        .orElseThrow(() ->
                                new CrmException(ErrorCode.VALIDATION_FAILED, "Not an enquiry type of the tenant"));
            } else {
                lockShownEnquiryType(enquiryTypeId);
            }
        });
        customer.change(details);
        customerRepository.flush();
        return get(id);
    }

    @Transactional
    public CustomerResponse changeStage(UUID id, ChangeCustomerStageRequest request) {
        currentUser.requireMember();
        Customer customer = findAndLock(id);
        customer.checkVersion(request.version());
        if (!settingsLinkService.lockCustomerStage(request.stageId())) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "Not a customer status of the tenant");
        }
        customer.moveToStage(request.stageId());
        customerRepository.flush();
        return get(id);
    }

    /** The person has been told that we hold their details (IPP3A). */
    @Transactional
    public CustomerResponse markPrivacyNotified(UUID id, MarkPrivacyNotifiedRequest request) {
        currentUser.requireMember();
        Customer customer = findAndLock(id);
        customer.checkVersion(request.version());
        Instant now = clock.instant();
        customer.markPrivacyNotified(now);
        customerLeadsService.markPrivacyNotified(currentUser.requireMember().tenantId(), id, now);
        customerRepository.flush();
        return get(id);
    }

    /** What the person told a member who may open the customer. Every change is kept. */
    @Transactional
    public CustomerResponse recordConsent(UUID id, RecordConsentRequest request) {
        currentUser.requireMember();
        Customer customer = findAndLock(id);
        if (customer.recordConsent(request.channel(), request.consent())) {
            keepChange(id, request.channel(), request.consent(), ConsentOrigin.MEMBER);
            customerRepository.flush();
        }
        return get(id);
    }

    /**
     * The consent sent with the website form, when a lead is made from the enquiry. The customer of that lead
     * may belong to a colleague; the caller has locked it.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordFormConsent(UUID customerId, boolean email, boolean sms) {
        if (!email && !sms) {
            return;
        }
        CurrentMember member = currentUser.requireMember();
        Customer customer = customerRepository
                .findAndLockIgnoringScope(member.tenantId(), customerId)
                .orElseThrow(() -> new CrmException(ErrorCode.CONCURRENCY_CONFLICT));
        if (email && customer.consentFromForm(MarketingChannel.EMAIL)) {
            keepChange(customerId, MarketingChannel.EMAIL, MarketingConsent.SUBSCRIBED, ConsentOrigin.WEBSITE_FORM);
        }
        if (sms && customer.consentFromForm(MarketingChannel.SMS)) {
            keepChange(customerId, MarketingChannel.SMS, MarketingConsent.SUBSCRIBED, ConsentOrigin.WEBSITE_FORM);
        }
        customerRepository.flush();
    }

    @Transactional(readOnly = true)
    public PageResponse<ConsentChangeResponse> consentChanges(UUID id, PageParams page) {
        get(id);
        PageResponse<ConsentChangeRow> rows = customerQueries.consentChanges(id, page);
        return new PageResponse<>(
                rows.items().stream()
                        .map(row -> new ConsentChangeResponse(
                                row.id(),
                                row.channel(),
                                row.consent(),
                                row.origin(),
                                Optional.ofNullable(row.byName()),
                                row.changedAt()))
                        .toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    private void keepChange(UUID customerId, MarketingChannel channel, MarketingConsent consent, ConsentOrigin origin) {
        marketingConsentChangeRepository.save(new MarketingConsentChange(customerId, channel, consent, origin));
    }

    public Optional<EmailContact> lockMarketingContact(UUID customerId) {
        UUID tenantId = TenantContext.currentTenant().orElseThrow();
        return customerRepository.findAndLockIgnoringScope(tenantId, customerId).map(customer -> {
            var person = customer.person();
            return new EmailContact(
                    person.name(),
                    person.email(),
                    customer.consentFor(MarketingChannel.EMAIL)
                            .filter(MarketingConsent.SUBSCRIBED::equals)
                            .isPresent(),
                    customer.getOwnerId(),
                    customer.getTeamId());
        });
    }

    /** Whether the customer has unsubscribed from marketing email. Read only: it takes no lock. */
    public boolean emailUnsubscribed(UUID customerId) {
        UUID tenantId = TenantContext.currentTenant().orElseThrow();
        return customerRepository
                .findEmailConsentIgnoringScope(tenantId, customerId)
                .filter(MarketingConsent.UNSUBSCRIBED.name()::equals)
                .isPresent();
    }

    public void unsubscribeMarketing(UUID customerId, boolean complaint) {
        UUID tenantId = TenantContext.currentTenant().orElseThrow();
        customerRepository.findAndLockIgnoringScope(tenantId, customerId).ifPresent(customer -> {
            if (customer.recordConsent(MarketingChannel.EMAIL, MarketingConsent.UNSUBSCRIBED)) {
                keepChange(
                        customerId,
                        MarketingChannel.EMAIL,
                        MarketingConsent.UNSUBSCRIBED,
                        complaint ? ConsentOrigin.SPAM_COMPLAINT : ConsentOrigin.UNSUBSCRIBE_LINK);
            }
        });
    }

    /** An active member within the role's "create for" reach. */
    private ActiveMember lockOwner(CurrentMember member, UUID ownerId) {
        ActiveMember owner = memberLookupService
                .lockActiveMember(ownerId)
                .orElseThrow(() -> new CrmException(ErrorCode.VALIDATION_FAILED, "Not an active member"));
        if (!member.mayCreateFor(owner.userId(), owner.teamId())) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return owner;
    }

    private void checkEmailFree(CurrentMember member, CustomerDetails details, Optional<UUID> customerId) {
        details.email().ifPresent(email -> {
            if (customerEmails.isTaken(member.tenantId(), email, customerId)) {
                throw new CrmException(ErrorCode.DUPLICATE_EMAIL);
            }
        });
    }

    private void lockShownEnquiryType(UUID id) {
        if (!settingsLinkService.lockEnquiryType(id).orElse(false)) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "Not a shown enquiry type of the tenant");
        }
    }

    private Customer findAndLock(UUID id) {
        return customerRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    private static CustomerDetails details(
            String name,
            Optional<String> companyName,
            Optional<String> jobTitle,
            Optional<String> phone,
            Optional<String> email,
            Optional<String> addressLine1,
            Optional<String> addressLine2,
            Optional<String> suburb,
            Optional<String> city,
            Optional<String> postcode,
            Optional<UUID> enquiryTypeId,
            Optional<String> remark) {
        return new CustomerDetails(
                name.strip(),
                clean(companyName),
                clean(jobTitle),
                clean(phone),
                clean(email),
                clean(addressLine1),
                clean(addressLine2),
                clean(suburb),
                clean(city),
                clean(postcode),
                Objects.requireNonNullElse(enquiryTypeId, Optional.empty()),
                clean(remark));
    }

    /** Stripped; blank or left out is empty. */
    private static Optional<String> clean(Optional<String> value) {
        return Objects.requireNonNullElse(value, Optional.<String>empty())
                .map(String::strip)
                .filter(text -> !text.isEmpty());
    }
}
