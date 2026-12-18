package com.splitstay.app.booking.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CancelledBookingBedReleasePolicyTest {

    private fun decide(
        bedExists: Boolean = true,
        bedStatus: String? = "LOCKED",
        activeBookingId: String? = "booking-1",
        bedOwnerId: String? = "owner-1",
        lockedByStudentId: String? = "student-1"
    ) = decideCancelledBookingBedAction(
        bedExists = bedExists,
        bedStatus = bedStatus,
        activeBookingId = activeBookingId,
        bedOwnerId = bedOwnerId,
        expectedOwnerId = "owner-1",
        lockedByStudentId = lockedByStudentId,
        expectedStudentId = "student-1",
        bookingId = "booking-1"
    )

    @Test
    fun releasesBedLockedByTheCancellingStudent() {
        assertEquals(
            CancelledBookingBedAction.RELEASE,
            decide()
        )
    }

    @Test
    fun releasesOccupiedBedLinkedToTheCancelledBooking() {
        assertEquals(
            CancelledBookingBedAction.RELEASE,
            decide(
                bedStatus = "OCCUPIED",
                lockedByStudentId = null
            )
        )
    }

    @Test
    fun treatsAlreadyAvailableUnlinkedBedAsReleased() {
        assertEquals(
            CancelledBookingBedAction.ALREADY_RELEASED,
            decide(
                bedStatus = "AVAILABLE",
                activeBookingId = null,
                lockedByStudentId = null
            )
        )
    }

    @Test
    fun refusesMissingBed() {
        assertEquals(
            CancelledBookingBedAction.REFUSE,
            decide(bedExists = false)
        )
    }

    @Test
    fun refusesBedOwnedByAnotherOwner() {
        assertEquals(
            CancelledBookingBedAction.REFUSE,
            decide(bedOwnerId = "another-owner")
        )
    }

    @Test
    fun refusesBedLinkedToAnotherBooking() {
        assertEquals(
            CancelledBookingBedAction.REFUSE,
            decide(activeBookingId = "another-booking")
        )
    }

    @Test
    fun refusesUnsupportedBedStatus() {
        assertEquals(
            CancelledBookingBedAction.REFUSE,
            decide(bedStatus = "NOTICE")
        )
    }

    @Test
    fun refusesLockedBedOwnedByAnotherStudent() {
        assertEquals(
            CancelledBookingBedAction.REFUSE,
            decide(lockedByStudentId = "another-student")
        )
    }
}
