package rw.itunda.core.repository

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import rw.itunda.core.domain.MapContributionStatus
import rw.itunda.core.domain.MapPlaceContribution

interface MapPlaceContributionRepository : JpaRepository<MapPlaceContribution, String> {
    fun findByUserIdAndStatus(userId: String, status: MapContributionStatus): List<MapPlaceContribution>

    fun findTop100ByUserIdOrderByCreatedAtDesc(userId: String): List<MapPlaceContribution>

    fun findByStatus(status: MapContributionStatus, pageable: Pageable): Page<MapPlaceContribution>
}
