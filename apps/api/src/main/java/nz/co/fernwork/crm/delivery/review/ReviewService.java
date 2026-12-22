package nz.co.fernwork.crm.delivery.review;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.delivery.review.dto.ProjectReviewResponse;
import nz.co.fernwork.crm.messaging.spi.MemberEmailService;
import nz.co.fernwork.crm.sales.spi.CustomerMarketingService;
import nz.co.fernwork.crm.sales.spi.MessageRecipientService;
import nz.co.fernwork.crm.sales.spi.MessageRecipientService.Recipient;
import nz.co.fernwork.crm.sales.spi.WorkRecordService;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Asks the customer of a project for a review and shows where it stands (docs/domain-model.md, "Reviews"; ADR 0010).
 * The review follows its project: whoever may open the project sees it and may ask. The request is an ordinary
 * one-to-one email from the project, so it is saved as an activity and replies reach the inbox. Nothing the
 * customer wrote is logged.
 */
@Service
public class ReviewService {

    private final ReviewRepository reviewRepository;
    private final WorkRecordService workRecordService;
    private final MessageRecipientService messageRecipientService;
    private final CustomerMarketingService customerMarketingService;
    private final MemberEmailService memberEmailService;
    private final TenantProfileService tenantProfileService;
    private final AuditLogService auditLogService;
    private final CurrentUser currentUser;
    private final Clock clock;
    private final String publicBaseUrl;

    ReviewService(
            ReviewRepository reviewRepository,
            WorkRecordService workRecordService,
            MessageRecipientService messageRecipientService,
            CustomerMarketingService customerMarketingService,
            MemberEmailService memberEmailService,
            TenantProfileService tenantProfileService,
            AuditLogService auditLogService,
            CurrentUser currentUser,
            Clock clock,
            @Value("${crm.public-base-url:}") String publicBaseUrl) {
        this.reviewRepository = reviewRepository;
        this.workRecordService = workRecordService;
        this.messageRecipientService = messageRecipientService;
        this.customerMarketingService = customerMarketingService;
        this.memberEmailService = memberEmailService;
        this.tenantProfileService = tenantProfileService;
        this.auditLogService = auditLogService;
        this.currentUser = currentUser;
        this.clock = clock;
        this.publicBaseUrl =
                publicBaseUrl.endsWith("/") ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1) : publicBaseUrl;
    }

    /** NOT_FOUND unless the member may open the project. */
    @Transactional(readOnly = true)
    public ProjectReviewResponse get(UUID projectId) {
        currentUser.requireMember();
        WorkRecord record = workRecordService.open(subject(projectId));
        return response(record, reviewRepository.findByProject(projectId));
    }

    /** "Ask for a review": the first request, or the same request again after a day. */
    @Transactional
    public ProjectReviewResponse request(UUID projectId) {
        CurrentMember member = currentUser.requireMember();
        WorkRecord record = workRecordService.lock(subject(projectId));
        Optional<Review> existing = reviewRepository.findByProject(projectId);
        Recipient recipient = messageRecipientService.of(record);
        String to = recipient
                .email()
                .orElseThrow(() -> new CrmException(ErrorCode.VALIDATION_FAILED, "The customer has no email"));
        Review review;
        if (existing.isPresent()) {
            review = existing.get();
            review.askAgain(member.userId(), clock.instant());
        } else {
            review = newReview(record, Optional.of(member.userId()));
        }
        reviewRepository.flush();
        send(record, recipient, to, review);
        return response(record, Optional.of(review));
    }

    /**
     * The request made when a project becomes Completed and the business asked for it: once per project, never
     * for a customer without an email or one who unsubscribed from marketing. Runs as the project's owner. False
     * when nothing was sent.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    boolean requestAutomatically(UUID projectId) {
        WorkRecord record = workRecordService.lock(subject(projectId));
        if (reviewRepository.findByProject(projectId).isPresent()
                || customerMarketingService.emailUnsubscribed(record.customerId())) {
            return false;
        }
        Recipient recipient = messageRecipientService.of(record);
        if (recipient.email().isEmpty()) {
            return false;
        }
        Review review = newReview(record, Optional.empty());
        reviewRepository.flush();
        send(record, recipient, recipient.email().get(), review);
        return true;
    }

    /** An admin deletes the review (an abusive comment, a request sent by mistake). Hidden, and audited. */
    @Transactional
    public void delete(UUID projectId) {
        CurrentMember member = currentUser.requireMember();
        if (!member.admin()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        workRecordService.lock(subject(projectId));
        Review review =
                reviewRepository.findByProject(projectId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        Review locked = reviewRepository
                .findAndLockById(review.getId())
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        locked.delete(clock.instant());
        auditLogService.recordDelete(member.userId(), "reviews", locked.getId());
    }

    private Review newReview(WorkRecord record, Optional<UUID> requestedBy) {
        return reviewRepository.save(Review.ask(
                record.customerId(),
                record.projectId().orElseThrow(),
                record.ownerId().orElseThrow(),
                record.teamId(),
                requestedBy,
                clock.instant()));
    }

    private void send(WorkRecord record, Recipient recipient, String to, Review review) {
        if (publicBaseUrl.isBlank()) {
            throw new CrmException(
                    ErrorCode.INTEGRATION_NOT_CONFIGURED, "The server has no public address for the link");
        }
        String business = tenantProfileService.current().name();
        String project = record.name().replaceAll("\\s+", " ").strip();
        String firstName = recipient.personName().strip().split("\\s+")[0];
        String subject = "How did we do on " + project + "?";
        String body = "Hi " + firstName + ",\n\n"
                + "Thank you for choosing " + business + ". We would love to know how " + project
                + " went. It takes a minute:\n\n"
                + publicBaseUrl + "/r/" + review.getToken() + "\n\n"
                + business;
        memberEmailService.sendFromProject(record.projectId().orElseThrow(), to, subject, body);
    }

    private ProjectReviewResponse response(WorkRecord record, Optional<Review> review) {
        Recipient recipient = messageRecipientService.of(record);
        boolean unsubscribed = customerMarketingService.emailUnsubscribed(record.customerId());
        return new ProjectReviewResponse(
                review.map(Review::status).orElse(ReviewStatus.NOT_ASKED),
                review.map(Review::getRequestedAt),
                review.flatMap(Review::getRating),
                review.flatMap(Review::getComment),
                review.flatMap(Review::getAnsweredAt),
                recipient.email().isPresent(),
                unsubscribed);
    }

    private static Subject subject(UUID projectId) {
        return new Subject(Optional.empty(), Optional.empty(), Optional.of(projectId));
    }
}
