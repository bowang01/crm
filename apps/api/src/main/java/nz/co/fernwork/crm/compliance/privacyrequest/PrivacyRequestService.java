package nz.co.fernwork.crm.compliance.privacyrequest;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import nz.co.fernwork.crm.activities.spi.ActivityPersonDataService;
import nz.co.fernwork.crm.activities.spi.ActivityPersonDataService.PersonFile;
import nz.co.fernwork.crm.calendar.spi.CalendarCleanupService;
import nz.co.fernwork.crm.campaigns.spi.CampaignPersonDataService;
import nz.co.fernwork.crm.compliance.privacyrequest.dto.CorrectPersonRequest;
import nz.co.fernwork.crm.compliance.privacyrequest.dto.CreatePrivacyRequestRequest;
import nz.co.fernwork.crm.compliance.privacyrequest.dto.DeclinePrivacyRequestRequest;
import nz.co.fernwork.crm.compliance.privacyrequest.dto.PersonMatchResponse;
import nz.co.fernwork.crm.compliance.privacyrequest.dto.PrivacyRequestResponse;
import nz.co.fernwork.crm.delivery.spi.DeliveryPersonDataService;
import nz.co.fernwork.crm.inbox.spi.InboxPersonDataService;
import nz.co.fernwork.crm.invoicing.spi.InvoicePersonDataService;
import nz.co.fernwork.crm.messaging.spi.MessagingPersonDataService;
import nz.co.fernwork.crm.pool.spi.PoolPersonDataService;
import nz.co.fernwork.crm.pool.spi.PoolPersonDataService.PoolCorrection;
import nz.co.fernwork.crm.sales.spi.CustomerPersonDataService;
import nz.co.fernwork.crm.sales.spi.CustomerPersonDataService.PersonCorrection;
import nz.co.fernwork.crm.sales.spi.CustomerPersonDataService.PersonInfo;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Answers the requests of people about their data (Privacy Act 2020): an export of everything held about
 * them, a correction in all records, and a purge that deletes it for good. Admins only. Each action completes
 * its request and goes to the audit log without personal values. A person is one customer
 * (docs/domain-model.md, "Privacy requests").
 */
@Service
public class PrivacyRequestService {

    /** Working days a business has to answer (Privacy Act 2020, section 40); public holidays are not skipped. */
    private static final int WORKING_DAYS_TO_ANSWER = 20;

    /** The export written to a temporary file; the caller streams it and deletes it. */
    record PersonExport(Path file) {}

    private final PrivacyRequestRepository privacyRequestRepository;
    private final PrivacyRequestQueries privacyRequestQueries;
    private final CustomerPersonDataService customerPersonDataService;
    private final ActivityPersonDataService activityPersonDataService;
    private final CalendarCleanupService calendarCleanupService;
    private final InvoicePersonDataService invoicePersonDataService;
    private final DeliveryPersonDataService deliveryPersonDataService;
    private final PoolPersonDataService poolPersonDataService;
    private final MessagingPersonDataService messagingPersonDataService;
    private final InboxPersonDataService inboxPersonDataService;
    private final CampaignPersonDataService campaignPersonDataService;
    private final TenantProfileService tenantProfileService;
    private final AuditLogService auditLogService;
    private final JsonMapper jsonMapper;
    private final CurrentUser currentUser;
    private final Clock clock;

    PrivacyRequestService(
            PrivacyRequestRepository privacyRequestRepository,
            PrivacyRequestQueries privacyRequestQueries,
            CustomerPersonDataService customerPersonDataService,
            ActivityPersonDataService activityPersonDataService,
            CalendarCleanupService calendarCleanupService,
            InvoicePersonDataService invoicePersonDataService,
            DeliveryPersonDataService deliveryPersonDataService,
            PoolPersonDataService poolPersonDataService,
            MessagingPersonDataService messagingPersonDataService,
            InboxPersonDataService inboxPersonDataService,
            CampaignPersonDataService campaignPersonDataService,
            TenantProfileService tenantProfileService,
            AuditLogService auditLogService,
            JsonMapper jsonMapper,
            CurrentUser currentUser,
            Clock clock) {
        this.privacyRequestRepository = privacyRequestRepository;
        this.privacyRequestQueries = privacyRequestQueries;
        this.customerPersonDataService = customerPersonDataService;
        this.activityPersonDataService = activityPersonDataService;
        this.calendarCleanupService = calendarCleanupService;
        this.invoicePersonDataService = invoicePersonDataService;
        this.deliveryPersonDataService = deliveryPersonDataService;
        this.poolPersonDataService = poolPersonDataService;
        this.messagingPersonDataService = messagingPersonDataService;
        this.inboxPersonDataService = inboxPersonDataService;
        this.campaignPersonDataService = campaignPersonDataService;
        this.tenantProfileService = tenantProfileService;
        this.auditLogService = auditLogService;
        this.jsonMapper = jsonMapper;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<PrivacyRequestResponse> list(PageParams page) {
        return privacyRequestQueries.list(requireAdmin().tenantId(), page);
    }

    @Transactional(readOnly = true)
    public PageResponse<PersonMatchResponse> searchPeople(String text) {
        requireAdmin();
        List<PersonMatchResponse> items = customerPersonDataService.search(text).stream()
                .map(match -> new PersonMatchResponse(
                        match.id(), match.name(), match.companyName(), match.email(), match.phone(), match.deleted()))
                .toList();
        return new PageResponse<>(items, 1, 20, items.size());
    }

    @Transactional
    public PrivacyRequestResponse create(CreatePrivacyRequestRequest request) {
        CurrentMember member = requireAdmin();
        customerPersonDataService.find(request.customerId()).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        Instant now = clock.instant();
        PrivacyRequestRecord created = privacyRequestRepository.save(
                PrivacyRequestRecord.open(request.type(), request.customerId(), now, dueAt(now)));
        return response(member, created.getId());
    }

    /**
     * Writes the data of the person to a ZIP file (data.json and the files) and completes an open request.
     * The ZIP is also written when the request is completed already, so it can be sent again.
     */
    @Transactional
    PersonExport export(UUID id) {
        CurrentMember member = requireAdmin();
        PrivacyRequestRecord request = lock(id);
        if (request.getType() != PrivacyRequestType.ACCESS || request.getStatus() == PrivacyRequestStatus.DECLINED) {
            throw new CrmException(ErrorCode.CONFLICT, "Not an open request to see the data");
        }
        UUID customerId = request.getCustomerId().orElseThrow(() -> new CrmException(ErrorCode.CONFLICT));
        PersonInfo person =
                customerPersonDataService.find(customerId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        Instant now = clock.instant();

        Map<String, List<ObjectNode>> sections = new LinkedHashMap<>();
        sections.putAll(customerPersonDataService.export(customerId));
        sections.putAll(activityPersonDataService.export(customerId, person.emails()));
        sections.putAll(poolPersonDataService.export(customerId, person.emails(), person.phones()));
        sections.put("sentMessages", messagingPersonDataService.export(customerId, person.emails()));
        sections.put("conversations", messagingPersonDataService.exportConversations(customerId, person.emails()));
        sections.put("invoices", invoicePersonDataService.export(customerId));
        sections.put("delivery", deliveryPersonDataService.export(customerId));
        sections.put("inboxMessages", inboxPersonDataService.export(customerId, person.emails()));
        sections.put("campaignRecipients", campaignPersonDataService.export(customerId));
        ObjectNode root = jsonMapper.createObjectNode();
        root.put("exportedAt", now.toString());
        sections.forEach((name, rows) -> root.set(name, jsonMapper.valueToTree(rows)));
        List<PersonFile> files = activityPersonDataService.files(customerId);

        Path temp = writeZip(root, files);
        // The file holds personal data: it must not stay behind when the transaction does not commit
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    try {
                        Files.deleteIfExists(temp);
                    } catch (IOException ignored) {
                        // Nothing more can be done; the operating system clears its temporary folder
                    }
                }
            }
        });
        request.completeOnFirstExport(member.userId(), now);
        auditLogService.recordExport(member.userId(), "customers", customerId);
        return new PersonExport(temp);
    }

    /** Corrects the person in the customer, all its leads and the invited people of meetings, then completes the request. */
    @Transactional
    public PrivacyRequestResponse correct(UUID id, CorrectPersonRequest correction) {
        CurrentMember member = requireAdmin();
        PrivacyRequestRecord request = lock(id);
        UUID customerId = requireOpen(request, PrivacyRequestType.CORRECTION);
        lockCustomer(customerId);
        PersonInfo person =
                customerPersonDataService.find(customerId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        List<String> changed = customerPersonDataService.correct(
                customerId,
                new PersonCorrection(
                        correction.name(),
                        correction.companyName(),
                        correction.jobTitle(),
                        correction.phone(),
                        correction.email(),
                        correction.addressLine1(),
                        correction.addressLine2(),
                        correction.suburb(),
                        correction.city(),
                        correction.postcode(),
                        correction.remark()));
        poolPersonDataService.correct(
                customerId,
                person.emails(),
                person.phones(),
                new PoolCorrection(
                        correction.name(), correction.companyName(), correction.phone(), correction.email()));
        Optional<String> newEmail = correction.email().map(String::strip).filter(text -> !text.isEmpty());
        Set<String> oldEmails = new LinkedHashSet<>(person.emails());
        newEmail.map(String::toLowerCase).ifPresent(oldEmails::remove);
        activityPersonDataService.replaceInvitedEmail(oldEmails, newEmail);
        newEmail.ifPresent(email -> inboxPersonDataService.correct(oldEmails, email));
        newEmail.ifPresent(email -> messagingPersonDataService.correct(oldEmails, email));
        auditLogService.recordCorrection(member.userId(), "customers", customerId, changed);
        request.complete(member.userId(), clock.instant(), "Details corrected");
        return response(member, id);
    }

    /**
     * Deletes the person and everything linked to them for good: files on disk (after the commit), activities,
     * tasks, meetings, notifications, quotes, projects, leads and the customer. The request stays, without the
     * customer. Cannot be undone, so the caller exports first when the person wants a copy.
     */
    @Transactional
    public PrivacyRequestResponse purge(UUID id) {
        CurrentMember member = requireAdmin();
        PrivacyRequestRecord request = lock(id);
        UUID customerId = requireOpen(request, PrivacyRequestType.PURGE);
        lockCustomer(customerId);
        PersonInfo person =
                customerPersonDataService.find(customerId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        // Before the messaging and activities purges: received mail points at its activity and at the message it
        // answers
        inboxPersonDataService.purge(customerId, person.emails());
        campaignPersonDataService.purge(customerId);
        // Before the activities purge: a sent message points at its activity. After the inbox purge: the
        // conversations go last, once no message points at them
        messagingPersonDataService.purge(customerId, person.emails());
        // Before the sales purge: an invoice points at its customer, project and quote
        invoicePersonDataService.purge(customerId);
        // Before the sales purge: a review points at its project and customer
        deliveryPersonDataService.purge(customerId);
        calendarCleanupService.deleteEventsAfterCommit(
                activityPersonDataService.purge(customerId, person.emails()).stream()
                        .map(event -> new CalendarCleanupService.EventRef(event.calendarUserId(), event.eventId()))
                        .toList());
        // Before the sales purge: a taken enquiry points at its lead
        poolPersonDataService.purge(customerId, person.emails(), person.phones());
        request.complete(member.userId(), clock.instant(), "Data deleted");
        // Flushes this request, then clears the customer of the others (foreign key)
        privacyRequestRepository.clearCustomer(member.tenantId(), customerId);
        customerPersonDataService.purge(customerId);
        auditLogService.recordPurge(member.userId(), "customers", customerId);
        return response(member, id);
    }

    @Transactional
    public PrivacyRequestResponse decline(UUID id, DeclinePrivacyRequestRequest request) {
        CurrentMember member = requireAdmin();
        PrivacyRequestRecord found = lock(id);
        found.decline(member.userId(), clock.instant(), request.note().strip());
        return response(member, id);
    }

    private UUID requireOpen(PrivacyRequestRecord request, PrivacyRequestType type) {
        if (request.getType() != type || request.getStatus() != PrivacyRequestStatus.OPEN) {
            throw new CrmException(ErrorCode.CONFLICT, "Not an open request of this kind");
        }
        return request.getCustomerId().orElseThrow(() -> new CrmException(ErrorCode.CONFLICT));
    }

    private void lockCustomer(UUID customerId) {
        if (!customerPersonDataService.lock(customerId)) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
    }

    private PrivacyRequestRecord lock(UUID id) {
        return privacyRequestRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    private PrivacyRequestResponse response(CurrentMember member, UUID id) {
        privacyRequestRepository.flush();
        return privacyRequestQueries
                .find(member.tenantId(), id)
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    /** Twenty working days (Monday to Friday) after the day the request came in, in the tenant's time zone. */
    private Instant dueAt(Instant receivedAt) {
        ZoneId zone = ZoneId.of(tenantProfileService.current().timeZone());
        LocalDate day = receivedAt.atZone(zone).toLocalDate();
        int left = WORKING_DAYS_TO_ANSWER;
        while (left > 0) {
            day = day.plusDays(1);
            if (day.getDayOfWeek() != DayOfWeek.SATURDAY && day.getDayOfWeek() != DayOfWeek.SUNDAY) {
                left--;
            }
        }
        return day.plusDays(1).atStartOfDay(zone).toInstant();
    }

    private Path writeZip(ObjectNode root, List<PersonFile> files) {
        Path temp = null;
        try {
            temp = Files.createTempFile("person-export-", ".zip");
            try (OutputStream out = Files.newOutputStream(temp);
                    ZipOutputStream zip = new ZipOutputStream(out)) {
                zip.putNextEntry(new ZipEntry("data.json"));
                zip.write(jsonMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(root));
                zip.closeEntry();
                for (PersonFile file : files) {
                    try (InputStream content = activityPersonDataService.open(file)) {
                        zip.putNextEntry(new ZipEntry(file.entryName()));
                        content.transferTo(zip);
                        zip.closeEntry();
                    } catch (CrmException missing) {
                        // The row is there but the content is not: it cannot be exported
                    }
                }
            }
            return temp;
        } catch (IOException | RuntimeException e) {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // The original failure is the one to report
                }
            }
            if (e instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new UncheckedIOException("Could not write the export", (IOException) e);
        }
    }

    private CurrentMember requireAdmin() {
        CurrentMember member = currentUser.requireMember();
        if (!member.admin()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member;
    }
}
