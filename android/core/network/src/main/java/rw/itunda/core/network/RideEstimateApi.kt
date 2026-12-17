package rw.itunda.core.network

import retrofit2.http.GET
import retrofit2.http.Query

// Real upfront fare preview (backend RideController GET /rides/trips/estimate, a pure read).
// Own Retrofit interface so the at-baseline ApiService.kt does not grow (TalkApi/HoodApi precedent).
data class RideFareEstimateResponse(val success: Boolean, val estimatedFare: java.math.BigDecimal)

interface RideEstimateApi {
    @GET("api/v1/rides/trips/estimate")
    suspend fun estimateFare(
        @Query("pickupLatitude") pickupLatitude: Double,
        @Query("pickupLongitude") pickupLongitude: Double,
        @Query("dropoffLatitude") dropoffLatitude: Double,
        @Query("dropoffLongitude") dropoffLongitude: Double,
    ): RideFareEstimateResponse
}
