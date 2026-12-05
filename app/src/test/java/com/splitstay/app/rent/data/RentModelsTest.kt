package com.splitstay.app.rent.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class RentModelsTest {

    @Test
    fun rentDueOnGraceEndDateIsNotOverdue() {
        val cycle = RentCycle(
            dueDate = "2026-12-01",
            graceEndDate = "2026-12-05",
            balance = 500.0,
            status = RentCycleStatus.DUE
        )

        assertEquals("DUE", cycle.displayStatus(LocalDate.parse("2026-12-05")))
    }

    @Test
    fun unpaidRentBecomesOverdueTheDayAfterGraceEnds() {
        val cycle = RentCycle(
            dueDate = "2026-12-01",
            graceEndDate = "2026-12-05",
            balance = 500.0,
            status = RentCycleStatus.DUE
        )

        assertEquals("OVERDUE", cycle.displayStatus(LocalDate.parse("2026-12-06")))
    }

    @Test
    fun partiallyPaidRentCanStillBecomeOverdue() {
        val cycle = RentCycle(
            dueDate = "2026-12-01",
            graceEndDate = "2026-12-05",
            amountPaid = 250.0,
            balance = 250.0,
            status = RentCycleStatus.PARTIALLY_PAID
        )

        assertEquals("OVERDUE", cycle.displayStatus(LocalDate.parse("2026-12-06")))
    }

    @Test
    fun fullyPaidCycleStaysPaidAfterGracePeriod() {
        val cycle = RentCycle(
            dueDate = "2026-12-01",
            graceEndDate = "2026-12-05",
            amountPaid = 500.0,
            balance = 0.0,
            status = RentCycleStatus.PAID
        )

        assertEquals("PAID", cycle.displayStatus(LocalDate.parse("2026-12-20")))
    }

    @Test
    fun overpaymentIsDisplayedAsCreditRatherThanPaid() {
        val cycle = RentCycle(
            amountDue = 500.0,
            amountPaid = 600.0,
            balance = 0.0,
            creditAmount = 100.0,
            status = "CREDIT"
        )

        assertEquals("CREDIT", cycle.displayStatus(LocalDate.parse("2026-12-20")))
    }

    @Test
    fun voidedCycleNeverAppearsAsOverdue() {
        val cycle = RentCycle(
            graceEndDate = "2026-12-01",
            balance = 0.0,
            status = "VOIDED"
        )

        assertEquals("VOIDED", cycle.displayStatus(LocalDate.parse("2026-12-20")))
    }

    @Test
    fun invalidGraceDateDoesNotInventOverdueStatus() {
        val cycle = RentCycle(
            graceEndDate = "not-a-date",
            balance = 100.0,
            status = RentCycleStatus.DUE
        )

        assertEquals("DUE", cycle.displayStatus(LocalDate.parse("2026-12-20")))
    }
}
