package nz.co.fernwork.crm.sales.customer;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.dto.ChangeCustomerStageRequest;
import nz.co.fernwork.crm.sales.customer.dto.CreateCustomerRequest;
import nz.co.fernwork.crm.sales.customer.dto.CustomerListItemResponse;
import nz.co.fernwork.crm.sales.customer.dto.CustomerResponse;
import nz.co.fernwork.crm.sales.customer.dto.HandOverCustomerRequest;
import nz.co.fernwork.crm.sales.customer.dto.MarkPrivacyNotifiedRequest;
import nz.co.fernwork.crm.sales.customer.dto.UpdateCustomerRequest;
import nz.co.fernwork.crm.sales.spi.CustomerDeletionListener;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.LinkedSource;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.HandOverScope;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService.ActiveMember;
import org.springframework.stereotype.Service;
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
    private final SettingsLinkService settingsLinkService;
    private final MemberLookupService memberLookupService;
    private final CustomerWork customerWork;
    private final List<CustomerDeletionListener> customerDeletionListeners;
    private final AuditLogService auditLogService;
    private final CurrentUser currentUser;
    private final Clock clock;

    CustomerService(
            CustomerRepository customerRepository,
            CustomerQueries customerQueries,
            CustomerEmails customerEmails,
            SettingsLinkService settingsLinkService,
            MemberLookupService memberLookupService,
            CustomerWork customerWork,
            List<CustomerDeletionListener> customerDeletionListeners,
            AuditLogService auditLogService,
            CurrentUser currentUser,
            Clock clock) {
        this.customerRepository = customerRepository;
        this.customerQueries = customerQueries;
        this.customerEmails = customerEmails;
        this.settingsLinkService = settingsLinkService;
        this.memberLookupService = memberLookupService;
        this.customerWork = customerWork;
        this.customerDeletionListeners = customerDeletionListeners;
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

        LinkedSource source = settingsLinkService
                .lockSource(request.sourceId())
                .filter(LinkedSource::active)
                .orElseThrow(() -> new CrmException(ErrorCode.VALIDATION_FAILED, "Not a shown source of the tenant"));
        details.enquiryTypeId().ifPresent(this::lockShownEnquiryType);
        Customer customer =
                Customer.create(details, request.sourceId(), clean(request.sourceDetail()), source.thirdParty());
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
     * Locks: customer, then the new owner's membership, then the status (docs/architecture.md).
     */
    @Transactional
    public CustomerResponse handOver(UUID id, HandOverCustomerRequest request) {
        CurrentMember member = currentUser.requireMember();
        if (!member.admin() && member.handOverScope() == HandOverScope.NONE) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        Customer customer = findAndLock(id);
        customer.checkVersion(request.version());
        ActiveMember owner = memberLookupService
                .lockActiveMember(request.toUserId())
                .orElseThrow(() -> new CrmException(ErrorCode.VALIDATION_FAILED, "Not an active member"));
        if (!member.mayHandOverTo(owner.userId(), owner.teamId())) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        if (customer.isEnquiryOnly()) {
            customer.takeFirstOwner(owner.userId(), owner.teamId(), settingsLinkService.lockNewCustomerStage());
        } else {
            customer.handOver(owner.userId(), owner.teamId());
        }
        customerRepository.flush();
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
        if (!member.mayDelete()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        Customer customer = findAndLock(id);
        Instant now = clock.instant();
        customer.delete(customerWork.hasOpenWork(member.tenantId(), id), now);
        customerRepository.flush();
        customerWork.deleteProjects(member.tenantId(), id, now);
        customerDeletionListeners.forEach(listener -> listener.customerDeleted(id, now));
        auditLogService.recordDelete(member.userId(), "customers", id);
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
        customer.markPrivacyNotified(clock.instant());
        customerRepository.flush();
        return get(id);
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
