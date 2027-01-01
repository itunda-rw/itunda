package rw.itunda.maps.web

import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.orm.ObjectOptimisticLockingFailureException
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import rw.itunda.auth.RateLimitExceededException
import rw.itunda.core.domain.MapContributionStatus
import rw.itunda.core.security.CurrentUser
import rw.itunda.core.web.ApiError
import rw.itunda.maps.ContributionAlreadyReviewedException
import rw.itunda.maps.ContributionNotFoundException
import rw.itunda.maps.InvalidContributionException
import rw.itunda.maps.NewContribution
import rw.itunda.maps.PlaceContributionService
import rw.itunda.maps.TooManyPendingContributionsException

/** Sending places in needs a signed-in user; reading the approved ones is public (see SecurityConfig). */
@RestController
@RequestMapping("/api/v1/maps")
class PlaceContributionController(private val service: PlaceContributionService) {
    @PostMapping("/contributions")
    fun submit(@RequestBody request: NewContribution, @AuthenticationPrincipal currentUser: CurrentUser): ResponseEntity<Map<String, Any?>> =
        ResponseEntity.status(HttpStatus.CREATED)
            .body(mapOf("success" to true, "contribution" to service.submit(currentUser.userId, request)))

    @GetMapping("/contributions/mine")
    fun mine(@AuthenticationPrincipal currentUser: CurrentUser): ResponseEntity<Map<String, Any?>> =
        ResponseEntity.ok(mapOf("success" to true, "contributions" to service.mine(currentUser.userId)))

    @GetMapping("/community-places")
    fun published(@RequestParam(defaultValue = "0") page: Int): ResponseEntity<Map<String, Any?>> {
        val (places, more) = service.published(page)
        return ResponseEntity.ok(mapOf("success" to true, "places" to places, "hasMore" to more))
    }

    @ExceptionHandler(InvalidContributionException::class)
    fun handleInvalid(ex: InvalidContributionException) =
        ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiError("INVALID_CONTRIBUTION", ex.message ?: "Bad request"))

    @ExceptionHandler(TooManyPendingContributionsException::class)
    fun handleTooMany(ex: TooManyPendingContributionsException) =
        ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(ApiError("TOO_MANY_PENDING_CONTRIBUTIONS", ex.message ?: "Too many"))

    @ExceptionHandler(RateLimitExceededException::class)
    fun handleRateLimit(ex: RateLimitExceededException) =
        ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(ApiError("RATE_LIMITED", ex.message ?: "Too many requests"))
}

// Under /api/v1/system so that SecurityConfig's hasRole("ADMIN") rule covers it.
@RestController
@RequestMapping("/api/v1/system/maps/contributions")
class PlaceContributionAdminController(private val service: PlaceContributionService) {
    @GetMapping
    fun list(
        @RequestParam(defaultValue = "PENDING") status: MapContributionStatus,
        @RequestParam(defaultValue = "0") page: Int,
    ): ResponseEntity<Map<String, Any?>> =
        ResponseEntity.ok(mapOf("success" to true, "contributions" to service.forReview(status, page)))

    @PostMapping("/{id}/approve")
    fun approve(@PathVariable id: String, @AuthenticationPrincipal currentUser: CurrentUser): ResponseEntity<Map<String, Any?>> =
        ResponseEntity.ok(mapOf("success" to true, "contribution" to service.review(currentUser.userId, id, approve = true)))

    @PostMapping("/{id}/reject")
    fun reject(@PathVariable id: String, @AuthenticationPrincipal currentUser: CurrentUser): ResponseEntity<Map<String, Any?>> =
        ResponseEntity.ok(mapOf("success" to true, "contribution" to service.review(currentUser.userId, id, approve = false)))

    @ExceptionHandler(ContributionNotFoundException::class)
    fun handleNotFound(ex: ContributionNotFoundException) =
        ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiError("CONTRIBUTION_NOT_FOUND", ex.message ?: "Not found"))

    @ExceptionHandler(ContributionAlreadyReviewedException::class, ObjectOptimisticLockingFailureException::class)
    fun handleAlreadyReviewed() =
        ResponseEntity.status(HttpStatus.CONFLICT).body(ApiError("CONTRIBUTION_ALREADY_REVIEWED", "Contribution has already been reviewed"))
}
