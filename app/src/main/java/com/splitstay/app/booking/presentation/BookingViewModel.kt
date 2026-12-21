
package com.splitstay.app.booking.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.splitstay.app.booking.data.BedInquiry
import com.splitstay.app.booking.data.BedInquiryStatus
import com.splitstay.app.booking.data.Booking
import com.splitstay.app.booking.data.BookingRepository
import com.splitstay.app.booking.data.OwnerUpiProfile
import com.splitstay.app.booking.data.PaymentAttempt
import com.splitstay.app.booking.data.StudentBedInquiryRepository
import com.splitstay.app.rent.data.RentRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class BookingUiState(
    val isLoading: Boolean = false,
    val isSubmitting: Boolean = false,
    val bookings: List<Booking> = emptyList(),
    val error: String? = null,
    val message: String? = null,

    val bedInquiries: List<BedInquiry> = emptyList(),
    val isLoadingInquiries: Boolean = false,
    val inquiryError: String? = null,

    val ownerBedInquiries: List<BedInquiry> = emptyList(),
    val isLoadingOwnerInquiries: Boolean = false,
    val ownerInquiryError: String? = null,

    val studentBedInquiries: List<BedInquiry> = emptyList(),
    val isLoadingStudentInquiries: Boolean = false,
    val studentInquiryError: String? = null,

    // PAYMENT: payment attempts for the selected booking
    val paymentAttempts: List<PaymentAttempt> = emptyList(),
    val isLoadingPaymentAttempts: Boolean = false,
    val paymentAttemptsError: String? = null,

    // PAYMENT: owner UPI profile
    val ownerUpiProfile: OwnerUpiProfile? = null,
    val isLoadingOwnerUpiProfile: Boolean = false,
    val ownerUpiProfileError: String? = null
)

class BookingViewModel(
    private val repository: BookingRepository,
    private val studentInquiryRepository: StudentBedInquiryRepository =
        StudentBedInquiryRepository(),
    private val rentRepository: RentRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookingUiState())
    val uiState: StateFlow<BookingUiState> = _uiState.asStateFlow()

    private var observationJob: Job? = null
    private var observedBookingOwnerRole: Boolean? = null
    private var inquiryObservationJob: Job? = null
    private var ownerInquiryObservationJob: Job? = null
    private var studentInquiryObservationJob: Job? = null
    private var paymentAttemptsObservationJob: Job? = null
    private var ownerUpiObservationJob: Job? = null

    private fun startSubmission() {
        _uiState.value = _uiState.value.copy(
            isSubmitting = true,
            error = null,
            message = null
        )
    }

    private fun submissionSuccess(message: String) {
        _uiState.value = _uiState.value.copy(
            isSubmitting = false,
            message = message,
            error = null
        )
    }

    private fun submissionFailure(
        exception: Exception,
        fallback: String
    ) {
        _uiState.value = _uiState.value.copy(
            isSubmitting = false,
            error = exception.message ?: fallback
        )
    }

    private fun submit(
        fallback: String,
        success: String,
        action: suspend () -> Unit
    ) {
        if (_uiState.value.isSubmitting) return

        viewModelScope.launch {
            startSubmission()

            try {
                action()
                submissionSuccess(success)
            } catch (e: Exception) {
                submissionFailure(e, fallback)
            }
        }
    }

    // ---------------------------------------------------------
    // STUDENT: NORMAL BOOKING
    // ---------------------------------------------------------

    fun requestBooking(
        propertyId: String,
        roomId: String,
        bedId: String,
        moveInDate: String
    ) {
        submit(
            fallback = "Unable to submit booking request.",
            success = "Booking request sent successfully."
        ) {
            repository.requestBooking(
                propertyId = propertyId,
                roomId = roomId,
                bedId = bedId,
                moveInDate = moveInDate
            )
        }
    }

    // ---------------------------------------------------------
    // STUDENT: MOVE-OUT
    // ---------------------------------------------------------

    fun requestMoveOut(
        bookingId: String,
        moveOutDate: String
    ) {
        submit(
            fallback = "Unable to submit move-out request.",
            success = "Move-out request sent to the owner."
        ) {
            repository.requestMoveOut(
                bookingId = bookingId,
                requestedMoveOutDate = moveOutDate
            )
        }
    }

    // ---------------------------------------------------------
    // STUDENT: EXTENSION
    // ---------------------------------------------------------

    fun requestExtension(
        bookingId: String,
        additionalDays: Int
    ) {
        submit(
            fallback = "Unable to submit extension request.",
            success = "Extension request sent to the owner."
        ) {
            repository.requestExtension(
                bookingId = bookingId,
                additionalDays = additionalDays
            )
        }
    }

    // ---------------------------------------------------------
    // OWNER: EARLY VACANCY CONFIRMATION
    // ---------------------------------------------------------

    fun confirmStudentVacated(
        bookingId: String,
        actualVacatedDate: String
    ) {
        submit(
            fallback = "Unable to confirm vacancy.",
            success = "Student vacancy confirmed. The bed will be available from the following day."
        ) {
            repository.confirmStudentVacated(
                bookingId = bookingId,
                actualVacatedDate = actualVacatedDate
            )
        }
    }

    // ---------------------------------------------------------
    // STUDENT: SUBMIT OCCUPIED-BED INQUIRY
    // ---------------------------------------------------------

    fun submitBedInquiry(
        propertyId: String,
        roomId: String,
        bedId: String,
        requestedMoveInDate: String,
        message: String
    ) {
        submit(
            fallback = "Unable to submit your inquiry.",
            success = "Your inquiry has been sent to the owner."
        ) {
            repository.submitBedInquiry(
                propertyId = propertyId,
                roomId = roomId,
                bedId = bedId,
                requestedMoveInDate = requestedMoveInDate,
                message = message
            )
        }
    }

    // ---------------------------------------------------------
    // OWNER: OBSERVE INQUIRIES FOR ONE EXACT BED
    // ---------------------------------------------------------

    fun observeBedInquiries(
        propertyId: String,
        roomId: String,
        bedId: String
    ) {
        inquiryObservationJob?.cancel()

        inquiryObservationJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoadingInquiries = true,
                inquiryError = null,
                bedInquiries = emptyList()
            )

            try {
                repository.observeBedInquiries(
                    propertyId = propertyId,
                    roomId = roomId,
                    bedId = bedId
                ).collect { inquiries ->
                    _uiState.value = _uiState.value.copy(
                        isLoadingInquiries = false,
                        bedInquiries = inquiries,
                        inquiryError = null
                    )
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoadingInquiries = false,
                    inquiryError = e.message
                        ?: "Unable to load bed inquiries."
                )
            }
        }
    }

    // ---------------------------------------------------------
    // OWNER: OBSERVE ALL INQUIRIES ADDRESSED TO THIS OWNER
    // ---------------------------------------------------------

    fun observeOwnerBedInquiries() {
        if (ownerInquiryObservationJob?.isActive == true) return
        ownerInquiryObservationJob?.cancel()

        ownerInquiryObservationJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoadingOwnerInquiries = true,
                ownerInquiryError = null
            )

            try {
                repository.observeOwnerBedInquiries().collect { inquiries ->
                    _uiState.value = _uiState.value.copy(
                        isLoadingOwnerInquiries = false,
                        ownerBedInquiries = inquiries,
                        ownerInquiryError = null
                    )
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoadingOwnerInquiries = false,
                    ownerInquiryError = e.message
                        ?: "Unable to load owner inquiries."
                )
            }
        }
    }

    // ---------------------------------------------------------
    // STUDENT: OBSERVE ALL INQUIRIES SUBMITTED BY THIS STUDENT
    // ---------------------------------------------------------

    fun observeStudentBedInquiries() {
        studentInquiryObservationJob?.cancel()

        studentInquiryObservationJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoadingStudentInquiries = true,
                studentInquiryError = null
            )

            try {
                studentInquiryRepository.observeStudentBedInquiries()
                    .collect { inquiries ->
                        _uiState.value = _uiState.value.copy(
                            isLoadingStudentInquiries = false,
                            studentBedInquiries = inquiries,
                            studentInquiryError = null
                        )
                    }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoadingStudentInquiries = false,
                    studentInquiryError = e.message
                        ?: "Unable to load your inquiries."
                )
            }
        }
    }

    fun refreshStudentBedInquiries() {
        observeStudentBedInquiries()
    }

    // ---------------------------------------------------------
    // OWNER: RESPOND TO AN INQUIRY
    // ---------------------------------------------------------

    fun updateBedInquiry(
        inquiryId: String,
        status: BedInquiryStatus,
        ownerReply: String
    ) {
        submit(
            fallback = "Unable to update inquiry.",
            success = "Inquiry updated successfully."
        ) {
            repository.updateBedInquiry(
                inquiryId = inquiryId,
                status = status,
                ownerReply = ownerReply
            )
        }
    }

    // ---------------------------------------------------------
    // STUDENT / OWNER: OBSERVE BOOKINGS
    // ---------------------------------------------------------

    fun observeStudentBookings() {
        observeBookings(isOwner = false)
    }

    fun observeOwnerBookings() {
        observeBookings(isOwner = true)
    }

    private fun observeBookings(isOwner: Boolean) {
        if (observationJob?.isActive == true && observedBookingOwnerRole == isOwner) return
        observationJob?.cancel()
        observedBookingOwnerRole = isOwner

        observationJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null
            )

            try {
                val bookingFlow = if (isOwner) {
                    repository.observeOwnerBookings()
                } else {
                    repository.observeStudentBookings()
                }

                bookingFlow.collect { bookings ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        bookings = bookings,
                        error = null
                    )
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = e.message ?: "Unable to load bookings."
                )
            }
        }
    }

    // ---------------------------------------------------------
    // OWNER: APPROVE / REJECT BOOKING
    // ---------------------------------------------------------

    fun approveBooking(bookingId: String) {
        submit(
            fallback = "Unable to approve booking.",
            success = "Booking approved. Student has 24 hours to submit the token payment."
        ) {
            repository.approveBooking(bookingId)
        }
    }

    fun rejectBooking(bookingId: String) {
        submit(
            fallback = "Unable to reject booking.",
            success = "Booking rejected. The bed is available again."
        ) {
            repository.rejectBooking(bookingId)
        }
    }

    // ---------------------------------------------------------
    // PAYMENT: OWNER UPI PROFILE
    // ---------------------------------------------------------

    fun saveOwnerUpiProfile(
        upiId: String,
        payeeName: String,
        qrImageUrl: String?
    ) {
        submit(
            fallback = "Unable to save UPI payment details.",
            success = "UPI payment details saved successfully."
        ) {
            repository.saveOwnerUpiProfile(
                upiId = upiId,
                payeeName = payeeName,
                qrImageUrl = qrImageUrl
            )
        }
    }

    fun observeOwnerUpiProfile() {
        ownerUpiObservationJob?.cancel()

        ownerUpiObservationJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoadingOwnerUpiProfile = true,
                ownerUpiProfileError = null
            )

            try {
                repository.observeOwnerUpiProfile().collect { profile ->
                    _uiState.value = _uiState.value.copy(
                        ownerUpiProfile = profile,
                        isLoadingOwnerUpiProfile = false,
                        ownerUpiProfileError = null
                    )
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoadingOwnerUpiProfile = false,
                    ownerUpiProfileError = e.message
                        ?: "Unable to load UPI payment details."
                )
            }
        }
    }

    fun loadOwnerUpiProfile(ownerId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoadingOwnerUpiProfile = true,
                ownerUpiProfileError = null
            )

            try {
                val profile = repository.getOwnerUpiProfile(ownerId)

                _uiState.value = _uiState.value.copy(
                    ownerUpiProfile = profile,
                    isLoadingOwnerUpiProfile = false,
                    ownerUpiProfileError = null
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoadingOwnerUpiProfile = false,
                    ownerUpiProfileError = e.message
                        ?: "Unable to load owner payment details."
                )
            }
        }
    }

    // ---------------------------------------------------------
    // PAYMENT: STUDENT SUBMITS TOKEN PAYMENT
    // ---------------------------------------------------------

    fun submitTokenPayment(
        bookingId: String,
        utr: String,
        proofImageUrl: String?
    ) {
        submit(
            fallback = "Unable to submit token payment details.",
            success = "Payment details submitted. The owner must verify the transaction."
        ) {
            repository.submitTokenPayment(
                bookingId = bookingId,
                utr = utr,
                proofImageUrl = proofImageUrl
            )
        }
    }

    // ---------------------------------------------------------
    // PAYMENT: OBSERVE PAYMENT ATTEMPTS FOR A BOOKING
    // ---------------------------------------------------------

    fun observePaymentAttempts(bookingId: String) {
        paymentAttemptsObservationJob?.cancel()

        paymentAttemptsObservationJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoadingPaymentAttempts = true,
                paymentAttemptsError = null,
                paymentAttempts = emptyList()
            )

            try {
                repository.observePaymentAttempts(bookingId)
                    .collect { attempts ->
                        _uiState.value = _uiState.value.copy(
                            paymentAttempts = attempts,
                            isLoadingPaymentAttempts = false,
                            paymentAttemptsError = null
                        )
                    }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoadingPaymentAttempts = false,
                    paymentAttemptsError = e.message
                        ?: "Unable to load payment attempts."
                )
            }
        }
    }

    // ---------------------------------------------------------
    // PAYMENT: OWNER VERIFIES PAYMENT
    // ---------------------------------------------------------

    fun verifyTokenPayment(
        bookingId: String,
        attemptId: String
    ) {
        if (_uiState.value.isSubmitting) return

        viewModelScope.launch {
            startSubmission()
            try {
                repository.verifyTokenPayment(
                    bookingId = bookingId,
                    attemptId = attemptId
                )

                // Token verification confirms the booking. Generate its rent
                // ledger immediately so the student's live rent listener can
                // display the new booking without waiting for another owner visit.
                val rentMessage = try {
                    rentRepository?.generateMissingCycles()
                    " Rent records have been refreshed."
                } catch (rentError: Exception) {
                    " Rent records could not be refreshed automatically; reopen Rent Management to retry."
                }

                submissionSuccess(
                    "Payment verified successfully. Booking is now confirmed.$rentMessage"
                )
            } catch (e: Exception) {
                submissionFailure(e, "Unable to verify token payment.")
            }
        }
    }

    // ---------------------------------------------------------
    // PAYMENT: OWNER REJECTS PAYMENT
    // ---------------------------------------------------------

    fun rejectTokenPayment(
        bookingId: String,
        attemptId: String,
        rejectionReason: String
    ) {
        submit(
            fallback = "Unable to reject token payment.",
            success = "Payment attempt rejected."
        ) {
            repository.rejectTokenPayment(
                bookingId = bookingId,
                attemptId = attemptId,
                rejectionReason = rejectionReason
            )
        }
    }

    // ---------------------------------------------------------
    // OWNER: APPROVE / REJECT MOVE-OUT
    // ---------------------------------------------------------

    fun approveMoveOutRequest(bookingId: String) {
        submit(
            fallback = "Unable to approve move-out request.",
            success = "Move-out request approved. Expected availability has been updated."
        ) {
            repository.approveMoveOutRequest(bookingId)
        }
    }

    fun rejectMoveOutRequest(bookingId: String) {
        submit(
            fallback = "Unable to reject move-out request.",
            success = "Move-out request rejected. The booking remains active."
        ) {
            repository.rejectMoveOutRequest(bookingId)
        }
    }

    // ---------------------------------------------------------
    // OWNER: APPROVE / REJECT EXTENSION
    // ---------------------------------------------------------

    fun approveExtensionRequest(bookingId: String) {
        submit(
            fallback = "Unable to approve extension request.",
            success = "Extension approved. Expected bed availability has been updated."
        ) {
            repository.approveExtensionRequest(bookingId)
        }
    }

    fun rejectExtensionRequest(bookingId: String) {
        submit(
            fallback = "Unable to reject extension request.",
            success = "Extension request rejected. The previous approved move-out date remains unchanged."
        ) {
            repository.rejectExtensionRequest(bookingId)
        }
    }

    // ---------------------------------------------------------
    // STUDENT: CANCEL PENDING BOOKING
    // ---------------------------------------------------------

    fun cancelBooking(bookingId: String) {
        if (_uiState.value.isSubmitting) return

        viewModelScope.launch {
            startSubmission()
            try {
                val bedReleaseCompleted = repository.cancelBooking(bookingId)
                submissionSuccess(
                    if (bedReleaseCompleted) {
                        "Booking cancelled. Bed release completed."
                    } else {
                        "Booking cancelled. Bed release is pending and will be retried when you reopen My Bookings."
                    }
                )
            } catch (e: Exception) {
                submissionFailure(e, "Unable to cancel booking.")
            }
        }
    }

    // ---------------------------------------------------------
    // CLEAR UI MESSAGES
    // ---------------------------------------------------------

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(
            error = null,
            message = null,
            inquiryError = null,
            ownerInquiryError = null,
            studentInquiryError = null,
            paymentAttemptsError = null,
            ownerUpiProfileError = null
        )
    }

    override fun onCleared() {
        observationJob?.cancel()
        inquiryObservationJob?.cancel()
        ownerInquiryObservationJob?.cancel()
        studentInquiryObservationJob?.cancel()
        paymentAttemptsObservationJob?.cancel()
        ownerUpiObservationJob?.cancel()
        super.onCleared()
    }
}

class BookingViewModelFactory(
    private val repository: BookingRepository,
    private val rentRepository: RentRepository? = null
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(BookingViewModel::class.java)) {
            return BookingViewModel(repository, rentRepository = rentRepository) as T
        }

        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
