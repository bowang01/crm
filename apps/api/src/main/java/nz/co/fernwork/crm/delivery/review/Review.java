package nz.co.fernwork.crm.delivery.review;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.crypto.LinkTokens;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * A customer's review of a finished project (docs/domain-model.md, "Reviews"). It starts when the customer is
 * asked and ends when they answer with 1 to 5 stars and an optional comment. It follows its project for access,
 * so it has no scope filter of its own; owner and team record who owned the project when the customer was asked.
 */
@Entity
@Table(name = "reviews")
public class Review extends BaseEntity {

    /** An unanswered request can be sent again after this long. */
    static final Duration RESEND_AFTER = Duration.ofHours(24);

    static final int MAX_COMMENT = 2000;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    @Column(name = "team_id", updatable = false)
    private UUID teamId;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    @Column(name = "token", nullable = false, updatable = false, length = 43)
    private String token;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "requested_by_id")
    private UUID requestedById;

    @Column(name = "rating")
    private Integer rating;

    @Column(name = "comment", length = MAX_COMMENT)
    private String comment;

    @Column(name = "answered_at")
    private Instant answeredAt;

    protected Review() {}

    /** The first request for a project; requestedBy is empty when it was made automatically. */
    static Review ask(
            UUID customerId,
            UUID projectId,
            UUID ownerId,
            Optional<UUID> teamId,
            Optional<UUID> requestedBy,
            Instant now) {
        Review review = new Review();
        review.customerId = customerId;
        review.projectId = projectId;
        review.ownerId = ownerId;
        review.teamId = teamId.orElse(null);
        review.token = LinkTokens.generate();
        review.requestedAt = now;
        review.requestedById = requestedBy.orElse(null);
        return review;
    }

    boolean isAnswered() {
        return answeredAt != null;
    }

    /**
     * The request email is sent again with the same link. CONFLICT once answered; TOO_MANY_REQUESTS when the
     * last request is less than a day old.
     */
    void askAgain(UUID requestedBy, Instant now) {
        if (isAnswered()) {
            throw new CrmException(ErrorCode.CONFLICT, "The customer already answered");
        }
        if (requestedAt.plus(RESEND_AFTER).isAfter(now)) {
            throw new CrmException(ErrorCode.TOO_MANY_REQUESTS, "The customer was asked less than a day ago");
        }
        requestedAt = now;
        requestedById = requestedBy;
    }

    /** The customer's answer: 1 to 5 stars and an optional comment. Final; CONFLICT when already answered. */
    void answer(int stars, Optional<String> text, Instant now) {
        if (isAnswered()) {
            throw new CrmException(ErrorCode.CONFLICT, "The review was already answered");
        }
        if (stars < 1 || stars > 5) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The rating is from 1 to 5 stars");
        }
        if (text.isPresent() && text.get().length() > MAX_COMMENT) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The comment is too long");
        }
        rating = stars;
        comment = text.orElse(null);
        answeredAt = now;
    }

    /** An admin hides it. */
    void delete(Instant now) {
        markDeleted(now);
    }

    ReviewStatus status() {
        return isAnswered() ? ReviewStatus.ANSWERED : ReviewStatus.ASKED;
    }

    UUID getCustomerId() {
        return customerId;
    }

    UUID getProjectId() {
        return projectId;
    }

    UUID getOwnerId() {
        return ownerId;
    }

    String getToken() {
        return token;
    }

    Instant getRequestedAt() {
        return requestedAt;
    }

    Optional<Integer> getRating() {
        return Optional.ofNullable(rating);
    }

    Optional<String> getComment() {
        return Optional.ofNullable(comment);
    }

    Optional<Instant> getAnsweredAt() {
        return Optional.ofNullable(answeredAt);
    }
}
