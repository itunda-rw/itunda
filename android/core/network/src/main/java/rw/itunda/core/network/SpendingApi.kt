package rw.itunda.core.network

import retrofit2.http.GET

// Real this-month vs last-month spending report (backend AccountController
// /spending/monthly-report, SpendingInsightService.getMonthlySpendingReport). Its own Retrofit
// interface so the at-baseline ApiService.kt does not grow, same precedent as TalkApi/HoodApi.
data class SpendingComparisonCategoryDto(
    val name: String,
    val currentAmount: java.math.BigDecimal,
    val previousAmount: java.math.BigDecimal,
    val percentChange: Int? = null,
)
data class MonthlySpendingReportResponse(
    val success: Boolean,
    val currentTotal: java.math.BigDecimal,
    val previousTotal: java.math.BigDecimal,
    val percentChange: Int? = null,
    val categories: List<SpendingComparisonCategoryDto> = emptyList(),
)

interface SpendingApi {
    @GET("api/v1/account/spending/monthly-report")
    suspend fun getMonthlySpendingReport(): MonthlySpendingReportResponse
}
