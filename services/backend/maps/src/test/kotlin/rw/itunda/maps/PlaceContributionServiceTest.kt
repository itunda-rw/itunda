package rw.itunda.maps

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import rw.itunda.auth.RateLimiter
import rw.itunda.core.domain.MapContributionKind
import rw.itunda.core.domain.MapContributionStatus
import rw.itunda.core.domain.MapPlaceContribution
import rw.itunda.core.repository.MapPlaceContributionRepository
import java.util.Optional

class PlaceContributionServiceTest : StringSpec({
    val shop = NewContribution(MapContributionKind.NEW_PLACE, "shop", "Mama Aline Shop", -1.95, 30.06, phone = "+250 788 000 000")

    fun repository(waiting: List<MapPlaceContribution> = emptyList()) = mockk<MapPlaceContributionRepository> {
        every { findByUserIdAndStatus(any(), any()) } returns waiting
        every { save(any()) } answers { firstArg() }
    }

    fun service(repository: MapPlaceContributionRepository) = PlaceContributionService(repository, mockk<RateLimiter>(relaxed = true))

    "what is sent waits for review" {
        val saved = service(repository()).submit("u1", shop)
        saved.status shouldBe MapContributionStatus.PENDING
        saved.userId shouldBe "u1"
    }

    "homes, places outside Rwanda and unsafe links are refused" {
        val service = service(repository())
        shouldThrow<InvalidContributionException> { service.submit("u1", shop.copy(category = "house")) }
        shouldThrow<InvalidContributionException> { service.submit("u1", shop.copy(latitude = 37.5, longitude = 127.0)) }
        shouldThrow<InvalidContributionException> { service.submit("u1", shop.copy(website = "javascript:alert(1)")) }
        shouldThrow<InvalidContributionException> { service.submit("u1", shop.copy(kind = MapContributionKind.CORRECTION)) }
    }

    "sending the same place again keeps the first" {
        val first = service(repository()).submit("u1", shop)
        val repository = repository(listOf(first))
        service(repository).submit("u1", shop).id shouldBe first.id
        verify(exactly = 0) { repository.save(any()) }
    }

    "a rejected place cannot be approved afterwards, an approved one can be taken down" {
        val place = service(repository()).submit("u1", shop)
        val repository = repository()
        every { repository.findById(place.id) } returns Optional.of(place)
        val service = service(repository)
        service.review("admin", place.id, approve = true).reviewedByUserId shouldBe "admin"
        shouldThrow<ContributionAlreadyReviewedException> { service.review("admin", place.id, approve = true) }
        service.review("admin", place.id, approve = false).status shouldBe MapContributionStatus.REJECTED
        shouldThrow<ContributionAlreadyReviewedException> { service.review("admin", place.id, approve = true) }
    }
})
