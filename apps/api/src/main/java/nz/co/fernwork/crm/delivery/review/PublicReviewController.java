package nz.co.fernwork.crm.delivery.review;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import nz.co.fernwork.crm.delivery.review.dto.AnswerReviewRequest;
import nz.co.fernwork.crm.delivery.review.dto.PublicReviewResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The public page of a review link: no session, no CSRF token; the secret in the path decides the tenant and the review. */
@RestController
@RequestMapping("/api/v1/public/reviews/{token}")
class PublicReviewController {

    private final ReviewAnswerService reviewAnswerService;

    PublicReviewController(ReviewAnswerService reviewAnswerService) {
        this.reviewAnswerService = reviewAnswerService;
    }

    @GetMapping
    ResponseEntity<PublicReviewResponse> getReviewPage(@PathVariable String token, HttpServletRequest request) {
        return noStore(reviewAnswerService.page(token, request.getRemoteAddr()));
    }

    @PostMapping("/answer")
    ResponseEntity<PublicReviewResponse> answerReview(
            @PathVariable String token, @Valid @RequestBody AnswerReviewRequest body, HttpServletRequest request) {
        return noStore(reviewAnswerService.answer(token, body, request.getRemoteAddr()));
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header("Referrer-Policy", "no-referrer")
                .body(body);
    }
}
