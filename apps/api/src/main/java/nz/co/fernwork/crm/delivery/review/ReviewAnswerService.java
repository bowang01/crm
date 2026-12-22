package nz.co.fernwork.crm.delivery.review;

import java.time.Clock;
import java.util.Optional;
import nz.co.fernwork.crm.activities.spi.ReviewNotificationService;
import nz.co.fernwork.crm.delivery.review.ReviewLookup.Target;
import nz.co.fernwork.crm.delivery.review.dto.AnswerReviewRequest;
import nz.co.fernwork.crm.delivery.review.dto.PublicReviewResponse;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PublicPageRateLimiter;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import nz.co.fernwork.crm.tenancy.spi.TenantWorkService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * The page a customer opens from a review link, and their answer (docs/adr/0010-delivery-wrap-up.md). There is no
 * session: the secret in the link decides the tenant and the review (ReviewLookup, a reviewed exception to the
 * tenant filter). Nothing the customer wrote is logged.
 */
@Service
class ReviewAnswerService {

    private final ReviewLookup reviewLookup;
    private final TenantWorkService tenantWorkService;
    private final ReviewRepository reviewRepository;
    private final ReviewNotificationService reviewNotificationService;
    private final TenantProfileService tenantProfileService;
    private final JdbcClient jdbcClient;
    private final PublicPageRateLimiter rateLimiter;
    private final Clock clock;

    ReviewAnswerService(
            ReviewLookup reviewLookup,
            TenantWorkService tenantWorkService,
            ReviewRepository reviewRepository,
            ReviewNotificationService reviewNotificationService,
            TenantProfileService tenantProfileService,
            JdbcClient jdbcClient,
            PublicPageRateLimiter rateLimiter,
            Clock clock) {
        this.reviewLookup = reviewLookup;
        this.tenantWorkService = tenantWorkService;
        this.reviewRepository = reviewRepository;
        this.reviewNotificationService = reviewNotificationService;
        this.tenantProfileService = tenantProfileService;
        this.jdbcClient = jdbcClient;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    PublicReviewResponse page(String token, String clientAddress) {
        Target target = find(token, clientAddress);
        return tenantWorkService.inTenant(target.tenantId(), () -> {
            Review review = reviewRepository
                    .findOne(target.reviewId())
                    .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
            return pageIn(review);
        });
    }

    /** CONFLICT when the review was answered already. */
    PublicReviewResponse answer(String token, AnswerReviewRequest request, String clientAddress) {
        Target target = find(token, clientAddress);
        Optional<String> comment = Optional.ofNullable(request.comment())
                .flatMap(value -> value)
                .map(String::strip)
                .filter(text -> !text.isEmpty());
        return tenantWorkService.inTenant(target.tenantId(), () -> {
            Review review = reviewRepository
                    .findAndLockById(target.reviewId())
                    .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
            review.answer(request.rating(), comment, clock.instant());
            reviewRepository.flush();
            reviewNotificationService.reviewReceived(review.getOwnerId(), review.getProjectId());
            return pageIn(review);
        });
    }

    private Target find(String token, String clientAddress) {
        Target target = reviewLookup.byToken(token).orElseThrow(() -> {
            rateLimiter.hitUnknownLink(clientAddress);
            return new CrmException(ErrorCode.NOT_FOUND);
        });
        rateLimiter.hitLink(token);
        return target;
    }

    private PublicReviewResponse pageIn(Review review) {
        String projectName = jdbcClient
                .sql("select name from projects where tenant_id = ? and id = ? and deleted_at is null")
                .params(review.getTenantId(), review.getProjectId())
                .query(String.class)
                .optional()
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        return new PublicReviewResponse(
                tenantProfileService.current().name(), projectName, review.isAnswered(), review.getRating());
    }
}
