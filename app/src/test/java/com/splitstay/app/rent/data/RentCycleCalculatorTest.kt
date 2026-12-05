package com.splitstay.app.rent.data

import com.splitstay.app.booking.data.Booking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RentCycleCalculatorTest {

    @Test
    fun firstMonthIsProratedAndFollowingCalendarMonthIsFull() {
        val booking = Booking(
            monthlyRent = 10_000.0,
            moveInDate = "2026-12-15",
            status = "APPROVED",
            tokenPaymentStatus = "VERIFIED"
        )

        val cycles = RentCycleCalculator.calculateCycles(
            booking = booking,
            throughDate = LocalDate.parse("2027-01-10")
        )

        assertEquals(2, cycles.size)
        assertEquals("2026-12", cycles[0].cycleId)
        assertEquals("2026-12-15", cycles[0].periodStart)
        assertEquals("2026-12-31", cycles[0].periodEnd)
        assertEquals(5_483.87, cycles[0].amountDue, 0.001)
        assertEquals("2026-12-15", cycles[0].dueDate)
        assertEquals("2026-12-19", cycles[0].graceEndDate)
        assertEquals("2027-01", cycles[1].cycleId)
        assertEquals(10_000.0, cycles[1].amountDue, 0.001)
        assertEquals("2027-01-01", cycles[1].dueDate)
    }

    @Test
    fun finalMonthIsProratedThroughApprovedMoveOutDate() {
        val booking = Booking(
            monthlyRent = 10_000.0,
            moveInDate = "2026-12-15",
            approvedMoveOutDate = "2027-01-15",
            status = "APPROVED",
            tokenPaymentStatus = "VERIFIED"
        )

        val cycles = RentCycleCalculator.calculateCycles(
            booking = booking,
            throughDate = LocalDate.parse("2027-01-10")
        )

        assertEquals("2027-01-15", cycles.last().periodEnd)
        assertEquals(4_838.71, cycles.last().amountDue, 0.001)
    }

    @Test
    fun ongoingCurrentMonthIsBilledAsAFullMonth() {
        val booking = Booking(
            monthlyRent = 8_500.0,
            moveInDate = "2026-11-10",
            status = "APPROVED",
            tokenPaymentStatus = "VERIFIED"
        )

        val cycles = RentCycleCalculator.calculateCycles(
            booking = booking,
            throughDate = LocalDate.parse("2026-12-04")
        )

        assertEquals(8_500.0, cycles.last().amountDue, 0.001)
        assertEquals("2026-12-31", cycles.last().periodEnd)
    }

    @Test
    fun tokenIsDeductedFromFirstMonthRent() {
        val booking = Booking(
            monthlyRent = 10_000.0,
            tokenAmount = 1_000.0,
            moveInDate = "2026-12-15",
            status = "APPROVED",
            tokenPaymentStatus = "VERIFIED"
        )

        val cycles = RentCycleCalculator.calculateCycles(
            booking = booking,
            throughDate = LocalDate.parse("2027-01-10")
        )

        assertEquals(5_483.87, cycles[0].amountDue, 0.001)
        assertEquals(1_000.0, cycles[0].tokenCreditApplied, 0.001)
        assertEquals(4_483.87, cycles[0].amountDue - cycles[0].tokenCreditApplied, 0.001)
        assertEquals(0.0, cycles[1].tokenCreditApplied, 0.001)
    }

    @Test
    fun unusedTokenCarriesForwardWhenFirstMonthRentIsLower() {
        val booking = Booking(
            monthlyRent = 10_000.0,
            tokenAmount = 1_000.0,
            moveInDate = "2026-12-30",
            status = "APPROVED",
            tokenPaymentStatus = "VERIFIED"
        )

        val cycles = RentCycleCalculator.calculateCycles(
            booking = booking,
            throughDate = LocalDate.parse("2027-01-10")
        )

        assertEquals(645.16, cycles[0].amountDue, 0.001)
        assertEquals(645.16, cycles[0].tokenCreditApplied, 0.001)
        assertEquals(354.84, cycles[1].tokenCreditApplied, 0.001)
        assertEquals(9_645.16, cycles[1].amountDue - cycles[1].tokenCreditApplied, 0.001)
    }

    @Test
    fun tokenFullyCoversFirstCycleAndRemainingCreditCarriesForward() {
        val booking = Booking(
            monthlyRent = 10_000.0,
            tokenAmount = 1_000.0,
            moveInDate = "2026-12-30",
            status = "APPROVED",
            tokenPaymentStatus = "VERIFIED"
        )

        val cycles = RentCycleCalculator.calculateCycles(
            booking = booking,
            throughDate = LocalDate.parse("2027-01-10")
        )

        assertEquals(2, cycles.size)

        // The token completely covers the first cycle.
        assertEquals(645.16, cycles[0].amountDue, 0.001)
        assertEquals(645.16, cycles[0].tokenCreditApplied, 0.001)
        assertEquals(
            0.0,
            cycles[0].amountDue - cycles[0].tokenCreditApplied,
            0.001
        )

        // Only the unused token amount is applied to the next cycle.
        assertEquals(354.84, cycles[1].tokenCreditApplied, 0.001)
        assertEquals(
            9_645.16,
            cycles[1].amountDue - cycles[1].tokenCreditApplied,
            0.001
        )
    }

    @Test
    fun cancelledBookingDoesNotGenerateRentOrRefundTokenCredit() {
        val booking = Booking(
            monthlyRent = 10_000.0,
            tokenAmount = 1_000.0,
            moveInDate = "2026-12-15",
            status = "CANCELLED",
            tokenPaymentStatus = "VERIFIED"
        )

        assertTrue(
            RentCycleCalculator.calculateCycles(
                booking = booking,
                throughDate = LocalDate.parse("2027-01-10")
            ).isEmpty()
        )
    }

    @Test
    fun tokenPaymentMustBeVerifiedBeforeRentCyclesAreGenerated() {
        val booking = Booking(
            monthlyRent = 8_500.0,
            moveInDate = "2026-11-10",
            status = "APPROVED",
            tokenPaymentStatus = "PENDING"
        )

        assertTrue(
            RentCycleCalculator.calculateCycles(
                booking = booking,
                throughDate = LocalDate.parse("2026-12-04")
            ).isEmpty()
        )
    }

    @Test
    fun completedBookingWithoutFinalStayDateDoesNotGenerateMoreRent() {
        val booking = Booking(
            monthlyRent = 10_000.0,
            moveInDate = "2026-12-15",
            status = "COMPLETED",
            tokenPaymentStatus = "VERIFIED"
        )

        assertTrue(
            RentCycleCalculator.calculateCycles(
                booking = booking,
                throughDate = LocalDate.parse("2027-01-31")
            ).isEmpty()
        )
    }

    @Test
    fun completedBookingUsesActualVacatedDateBeforeApprovedMoveOutDate() {
        val booking = Booking(
            monthlyRent = 10_000.0,
            moveInDate = "2026-12-15",
            approvedMoveOutDate = "2027-01-20",
            actualVacatedDate = "2027-01-10",
            bedAvailableFrom = "2027-01-11",
            status = "COMPLETED",
            tokenPaymentStatus = "VERIFIED"
        )

        val cycles = RentCycleCalculator.calculateCycles(
            booking = booking,
            throughDate = LocalDate.parse("2027-01-31")
        )

        assertEquals("2027-01-10", cycles.last().periodEnd)
        assertEquals(3_225.81, cycles.last().amountDue, 0.001)
    }

    @Test
    fun completedBookingUsesBedAvailabilityBeforeApprovedMoveOutWhenActualDateIsMissing() {
        val booking = Booking(
            monthlyRent = 10_000.0,
            moveInDate = "2026-12-15",
            approvedMoveOutDate = "2027-01-20",
            bedAvailableFrom = "2027-01-11",
            status = "COMPLETED",
            tokenPaymentStatus = "VERIFIED"
        )

        val cycles = RentCycleCalculator.calculateCycles(
            booking = booking,
            throughDate = LocalDate.parse("2027-01-31")
        )

        assertEquals("2027-01-10", cycles.last().periodEnd)
        assertEquals(3_225.81, cycles.last().amountDue, 0.001)
    }

}