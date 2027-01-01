package rw.itunda.maps

import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import rw.itunda.auth.RateLimiter
import rw.itunda.core.domain.MapContributionKind
import rw.itunda.core.domain.MapContributionStatus
import rw.itunda.core.domain.MapPlaceContribution
import rw.itunda.core.repository.MapPlaceContributionRepository
import java.time.Duration
import java.time.Instant
import java.util.UUID

class InvalidContributionException(message: String) : RuntimeException(message)
class TooManyPendingContributionsException : RuntimeException("Too many places are waiting for review")
class ContributionNotFoundException : RuntimeException("Contribution not found")
class ContributionAlreadyReviewedException : RuntimeException("Contribution has already been reviewed")

data class NewContribution(
    val kind: MapContributionKind,
    val category: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val replacesName: String? = null,
    val phone: String? = null,
    val openingHours: String? = null,
    val website: String? = null,
    val note: String? = null,
)

/** What anyone may read: nothing about who sent it, and not the note to the reviewer. */
data class CommunityPlace(
    val id: String,
    val kind: MapContributionKind,
    val category: String,
    val name: String,
    val replacesName: String?,
    val latitude: Double,
    val longitude: Double,
    val phone: String?,
    val openingHours: String?,
    val website: String?,
)

/**
 * Shops and other public places that people add or correct. Homes are deliberately not a category: publishing
 * where a named person lives is not something a stranger should be able to do.
 */
@Service
class PlaceContributionService(
    private val repository: MapPlaceContributionRepository,
    private val rateLimiter: RateLimiter,
) {
    @Transactional
    fun submit(userId: String, sent: NewContribution): MapPlaceContribution {
        rateLimiter.checkLimit("maps:contribute:$userId", limit = SUBMISSIONS_PER_HOUR, window = Duration.ofHours(1))
        val name = required(sent.name, "name", 120)
        val category = sent.category.trim().lowercase()
        if (category !in CATEGORIES) throw InvalidContributionException("Unknown category")
        if (sent.latitude !in SOUTH..NORTH || sent.longitude !in WEST..EAST) {
            throw InvalidContributionException("The place must be in Rwanda")
        }
        val replaces = optional(sent.replacesName, "replacesName", 120)
        if (sent.kind == MapContributionKind.CORRECTION && replaces == null) {
            throw InvalidContributionException("A correction must say which place it corrects")
        }
        val phone = optional(sent.phone, "phone", 40)
        if (phone != null && !PHONE.matches(phone)) throw InvalidContributionException("Invalid phone number")
        val website = optional(sent.website, "website", 200)
        if (website != null && !WEBSITE.matches(website)) throw InvalidContributionException("Website must start with http:// or https://")

        val waiting = repository.findByUserIdAndStatus(userId, MapContributionStatus.PENDING)
        // Sending the same thing twice (a retry on a bad connection) keeps the first.
        waiting.firstOrNull {
            it.name.equals(name, ignoreCase = true) && it.kind == sent.kind &&
                kotlin.math.abs(it.latitude - sent.latitude) < SAME_SPOT && kotlin.math.abs(it.longitude - sent.longitude) < SAME_SPOT
        }?.let { return it }
        if (waiting.size >= MOST_WAITING) throw TooManyPendingContributionsException()

        return repository.save(
            MapPlaceContribution(
                id = "mpc_" + UUID.randomUUID().toString().replace("-", ""),
                userId = userId,
                kind = sent.kind,
                category = category,
                name = name,
                replacesName = replaces,
                latitude = sent.latitude,
                longitude = sent.longitude,
                phone = phone,
                openingHours = optional(sent.openingHours, "openingHours", 120),
                website = website,
                note = optional(sent.note, "note", 500),
            ),
        )
    }

    fun mine(userId: String): List<MapPlaceContribution> = repository.findTop100ByUserIdOrderByCreatedAtDesc(userId)

    fun published(page: Int): Pair<List<CommunityPlace>, Boolean> {
        val found = repository.findByStatus(
            MapContributionStatus.APPROVED,
            PageRequest.of(page.coerceAtLeast(0), PAGE, Sort.by("createdAt", "id")),
        )
        val places = found.content.map {
            CommunityPlace(it.id, it.kind, it.category, it.name, it.replacesName, it.latitude, it.longitude, it.phone, it.openingHours, it.website)
        }
        return places to found.hasNext()
    }

    fun forReview(status: MapContributionStatus, page: Int): List<MapPlaceContribution> =
        repository.findByStatus(status, PageRequest.of(page.coerceAtLeast(0), REVIEW_PAGE, Sort.by("createdAt", "id"))).content

    /** A waiting one can be approved or rejected; an approved one can still be taken down. */
    @Transactional
    fun review(adminId: String, id: String, approve: Boolean): MapPlaceContribution {
        val found = repository.findById(id).orElseThrow { ContributionNotFoundException() }
        val allowed = found.status == MapContributionStatus.PENDING ||
            (!approve && found.status == MapContributionStatus.APPROVED)
        if (!allowed) throw ContributionAlreadyReviewedException()
        found.status = if (approve) MapContributionStatus.APPROVED else MapContributionStatus.REJECTED
        found.reviewedByUserId = adminId
        found.reviewedAt = Instant.now()
        return repository.save(found)
    }

    private fun required(value: String, field: String, most: Int): String =
        optional(value, field, most)?.takeIf { it.length >= 2 } ?: throw InvalidContributionException("$field is too short")

    /** Trimmed, with control characters (line breaks included) made into spaces; null when empty. */
    private fun optional(value: String?, field: String, most: Int): String? {
        val clean = value?.replace(CONTROL, " ")?.trim().orEmpty()
        if (clean.length > most) throw InvalidContributionException("$field is too long")
        return clean.ifEmpty { null }
    }

    companion object {
        val CATEGORIES = setOf(
            "shop", "restaurant", "cafe", "market", "pharmacy", "clinic", "hospital", "bank", "money_transfer", "fuel",
            "hotel", "school", "place_of_worship", "bus_stop", "motorcycle_taxi", "other",
        )
        private val PHONE = Regex("[+0-9][0-9 ;+-]{6,39}")
        private val WEBSITE = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
        private val CONTROL = Regex("\\p{Cntrl}+")
        private const val SOUTH = -2.9
        private const val NORTH = -1.0
        private const val WEST = 28.8
        private const val EAST = 31.0
        private const val SAME_SPOT = 0.0005
        private const val MOST_WAITING = 20
        private const val SUBMISSIONS_PER_HOUR = 10
        private const val PAGE = 500
        private const val REVIEW_PAGE = 50
    }
}
