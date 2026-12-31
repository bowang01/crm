package nz.co.fernwork.crm.delivery.review;

import java.util.UUID;
import nz.co.fernwork.crm.delivery.review.dto.ProjectReviewResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The review of a project, for whoever may open the project (docs/adr/0010-delivery-wrap-up.md). */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/review")
class ReviewController {

    private final ReviewService reviewService;

    ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping
    ProjectReviewResponse getReview(@PathVariable UUID projectId) {
        return reviewService.get(projectId);
    }

    /** Emails the customer the review link; the same link again only after a day. */
    @PostMapping("/request")
    ProjectReviewResponse askForReview(@PathVariable UUID projectId) {
        return reviewService.request(projectId);
    }

    /** Admins only. */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteReview(@PathVariable UUID projectId) {
        reviewService.delete(projectId);
    }
}
