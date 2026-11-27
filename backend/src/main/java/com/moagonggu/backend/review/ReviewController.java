package com.moagonggu.backend.review;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReviewController {
    public record CreateReviewRequest(@Min(1) @Max(5) int rating, @Size(max = 1000) String content) {}

    private final ReviewService reviews;

    public ReviewController(ReviewService reviews) {
        this.reviews = reviews;
    }

    @GetMapping("/api/me/orders/{orderId}/reviews")
    public ReviewService.ReviewStatus status(@PathVariable UUID orderId, Authentication authentication) {
        return reviews.status(orderId, authentication);
    }

    @PostMapping("/api/me/orders/{orderId}/reviews")
    public ReviewService.ReviewStatus submit(@PathVariable UUID orderId,
            @Valid @RequestBody CreateReviewRequest request, Authentication authentication) {
        return reviews.submit(orderId, request.rating(), request.content(), authentication);
    }
}
