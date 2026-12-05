package com.splitstay.app.rent.data

import com.splitstay.app.booking.data.Booking
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * Calendar-month rent calculation.
 * - Move-in and final occupied dates are inclusive.
 * - Partial months are prorated by actual calendar days.
 * - The token is applied against the first month's rent.
 * - Any unused token balance carries into subsequent months.
 * - The due date and following four calendar days form the grace period.
 */
object RentCycleCalculator {

    fun calculateCycles(
        booking: Booking,
        throughDate: LocalDate = LocalDate.now()
    ): List<RentCycleDraft> {
        if (booking.status !in listOf("APPROVED", "COMPLETED")) return emptyList()
        if (booking.tokenPaymentStatus != "VERIFIED") return emptyList()
        if (booking.monthlyRent <= 0.0 || booking.moveInDate.isBlank()) return emptyList()

        val moveIn = parseDate(booking.moveInDate) ?: return emptyList()
        val knownFinalStayDate = resolveFinalStayDate(booking)
        // A completed booking without a recorded final occupied date must not
        // generate more rent. Leave legacy records untouched for manual review.
        if (booking.status == "COMPLETED" && knownFinalStayDate == null) return emptyList()

        val currentMonth = YearMonth.from(throughDate)
        val currentMonthEnd = currentMonth.atEndOfMonth()

        val calculationEnd = when {
            knownFinalStayDate == null -> currentMonthEnd
            YearMonth.from(knownFinalStayDate).isAfter(currentMonth) -> currentMonthEnd
            else -> knownFinalStayDate
        }

        if (calculationEnd.isBefore(moveIn)) return emptyList()

        val cycles = mutableListOf<RentCycleDraft>()
        var remainingTokenCredit = money(booking.tokenAmount.coerceAtLeast(0.0))

        var month = YearMonth.from(moveIn)
        val lastMonth = YearMonth.from(calculationEnd)

        while (!month.isAfter(lastMonth)) {
            val monthStart = month.atDay(1)
            val monthEnd = month.atEndOfMonth()

            val occupiedStart = maxOf(moveIn, monthStart)
            val occupiedEnd = minOf(calculationEnd, monthEnd)

            if (!occupiedEnd.isBefore(occupiedStart)) {
                val occupiedDays =
                    ChronoUnit.DAYS.between(occupiedStart, occupiedEnd) + 1L

                val daysInMonth = month.lengthOfMonth().toLong()

                val grossRent = BigDecimal.valueOf(booking.monthlyRent)
                    .multiply(BigDecimal.valueOf(occupiedDays))
                    .divide(
                        BigDecimal.valueOf(daysInMonth),
                        2,
                        RoundingMode.HALF_UP
                    )
                    .toDouble()

                if (grossRent > 0.0) {
                    val tokenApplied = money(
                        minOf(grossRent, remainingTokenCredit)
                    )

                    remainingTokenCredit = money(
                        (remainingTokenCredit - tokenApplied).coerceAtLeast(0.0)
                    )

                    val dueDate =
                        if (month == YearMonth.from(moveIn) &&
                            occupiedStart.isAfter(monthStart)
                        ) {
                            occupiedStart
                        } else {
                            monthStart
                        }

                    cycles += RentCycleDraft(
                        cycleId = month.toString(),
                        month = month.toString(),
                        periodStart = occupiedStart.toString(),
                        periodEnd = occupiedEnd.toString(),
                        dueDate = dueDate.toString(),
                        graceEndDate = dueDate.plusDays(4).toString(),
                        monthlyRent = money(booking.monthlyRent),
                        amountDue = grossRent,
                        tokenCreditApplied = tokenApplied
                    )
                }
            }

            month = month.plusMonths(1)
        }

        return cycles
    }

    private fun resolveFinalStayDate(booking: Booking): LocalDate? {
        val actualVacated = parseDate(booking.actualVacatedDate)
        if (actualVacated != null) return actualVacated

        if (booking.status == "COMPLETED") {
            val bedAvailable = parseDate(booking.bedAvailableFrom)
            if (bedAvailable != null) return bedAvailable.minusDays(1)
        }

        return parseDate(booking.approvedMoveOutDate)
    }

    private fun parseDate(value: String): LocalDate? =
        value.takeIf { it.isNotBlank() }
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    private fun money(value: Double): Double =
        BigDecimal.valueOf(value)
            .setScale(2, RoundingMode.HALF_UP)
            .toDouble()
}