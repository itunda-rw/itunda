package rw.itunda.core.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.Version
import java.time.Instant

enum class MapContributionKind { NEW_PLACE, CORRECTION }

enum class MapContributionStatus { PENDING, APPROVED, REJECTED }

/**
 * A place, or a correction to one, sent by a signed-in person from itunda Maps. Only APPROVED rows are ever shown
 * to anyone but their sender and an admin. [note] is for the reviewer and is never published.
 */
@Entity
@Table(name = "map_place_contributions")
class MapPlaceContribution(
    @Id
    @Column(length = 64)
    val id: String,
    @Column(name = "user_id", nullable = false, length = 64)
    val userId: String,
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    val kind: MapContributionKind,
    @Column(nullable = false, length = 32)
    val category: String,
    @Column(nullable = false, length = 120)
    val name: String,
    @Column(name = "replaces_name", length = 120)
    val replacesName: String? = null,
    @Column(nullable = false)
    val latitude: Double,
    @Column(nullable = false)
    val longitude: Double,
    @Column(length = 40)
    val phone: String? = null,
    @Column(name = "opening_hours", length = 120)
    val openingHours: String? = null,
    @Column(length = 200)
    val website: String? = null,
    @Column(length = 500)
    val note: String? = null,
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    var status: MapContributionStatus = MapContributionStatus.PENDING,
    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now(),
    @Column(name = "reviewed_by_user_id", length = 64)
    var reviewedByUserId: String? = null,
    @Column(name = "reviewed_at")
    var reviewedAt: Instant? = null,
    // Two admins deciding at once must not silently overwrite each other.
    @Version
    val version: Long = 0,
) {
    protected constructor() : this(
        id = "", userId = "", kind = MapContributionKind.NEW_PLACE, category = "", name = "", latitude = 0.0, longitude = 0.0,
    )
}
