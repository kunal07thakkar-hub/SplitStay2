
package com.splitstay.app.rent.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.splitstay.app.booking.data.OwnerUpiProfile
import com.splitstay.app.rent.data.RentCycle
import com.splitstay.app.rent.data.RentPaymentAttempt
import com.google.firebase.firestore.FirebaseFirestoreException
import com.splitstay.app.rent.data.RentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class RentUiState(
    val cycles: List<RentCycle> = emptyList(),
    val latestBookingId: String? = null,
    val paymentAttempts: List<RentPaymentAttempt> = emptyList(),
    val ownerUpiProfile: OwnerUpiProfile? = null,
    val isLoading: Boolean = false,
    val isGenerating: Boolean = false,
    val isSubmitting: Boolean = false,
    val error: String? = null,
    val message: String? = null
)

class RentViewModel(
    private val repository: RentRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(RentUiState())
    val uiState: StateFlow<RentUiState> = _uiState.asStateFlow()

    private var cyclesJob: Job? = null
    private var observedCyclesOwnerRole: Boolean? = null
    private var attemptsJob: Job? = null

    private fun describeFirestoreFailure(
        operation: String,
        error: Throwable,
        fallback: String
    ): String {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

        return if (firestoreError != null) {
            "$operation failed (${firestoreError.code}): ${firestoreError.message ?: fallback}"
        } else {
            "$operation failed: ${error.message ?: fallback}"
        }
    }

    fun observeStudentCycles() = observeCycles(isOwner = false)
    fun observeOwnerCycles() = observeCycles(isOwner = true)

    private fun observeCycles(isOwner: Boolean) {
        if (cyclesJob?.isActive == true && observedCyclesOwnerRole == isOwner) return
        cyclesJob?.cancel()
        observedCyclesOwnerRole = isOwner
        cyclesJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            try {
                val flow = if (isOwner) {
                    repository.observeOwnerCycles()
                } else {
                    repository.observeStudentCycles()
                }
                flow.collect { cycles ->
                    _uiState.value = _uiState.value.copy(
                        cycles = cycles,
                        latestBookingId = cycles.firstOrNull()?.bookingId,
                        isLoading = false,
                        error = null
                    )
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = describeFirestoreFailure(
                        if (isOwner) "Loading owner rent records" else "Loading student rent records",
                        e,
                        "Unable to load rent records."
                    )
                )
            }
        }
    }

    fun generateMissingCycles() {
        if (_uiState.value.isGenerating) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isGenerating = true,
                error = null,
                message = null
            )
            try {
                val count = repository.generateMissingCycles()
                _uiState.value = _uiState.value.copy(
                    isGenerating = false,
                    message = if (count == 0) {
                        "Rent records are up to date."
                    } else {
                        "$count rent record${if (count == 1) "" else "s"} created or recalculated."
                    }
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _uiState.value = _uiState.value.copy(
                    isGenerating = false,
                    error = describeFirestoreFailure(
                        "Generating owner rent records",
                        e,
                        "Unable to generate rent records."
                    )
                )
            }
        }
    }

    fun observePaymentAttempts(bookingId: String, cycleId: String) {
        attemptsJob?.cancel()
        attemptsJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(paymentAttempts = emptyList(), error = null)
            try {
                repository.observePaymentAttempts(bookingId, cycleId).collect { attempts ->
                    _uiState.value = _uiState.value.copy(paymentAttempts = attempts)
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    error = e.message ?: "Unable to load rent payment submissions."
                )
            }
        }
    }

    fun loadOwnerUpiProfile(ownerId: String) {
        _uiState.value = _uiState.value.copy(ownerUpiProfile = null)
        viewModelScope.launch {
            try {
                val profile = repository.getOwnerUpiProfile(ownerId)
                _uiState.value = _uiState.value.copy(ownerUpiProfile = profile)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    ownerUpiProfile = null,
                    error = e.message ?: "Unable to load owner payment instructions."
                )
            }
        }
    }

    fun submitPayment(bookingId: String, cycleId: String, amount: Double, utr: String) {
        runSubmission("Unable to submit rent payment details.", "Rent payment details submitted. The owner must verify the transaction.") {
            repository.submitPayment(bookingId, cycleId, amount, utr)
        }
    }

    fun verifyPayment(bookingId: String, cycleId: String, attemptId: String) {
        runSubmission("Unable to verify rent payment.", "Rent payment verified and ledger updated.") {
            repository.verifyPayment(bookingId, cycleId, attemptId)
        }
    }

    fun rejectPayment(bookingId: String, cycleId: String, attemptId: String, reason: String) {
        runSubmission("Unable to reject rent payment.", "Rent payment submission rejected.") {
            repository.rejectPayment(bookingId, cycleId, attemptId, reason)
        }
    }

    private fun runSubmission(
        fallback: String,
        success: String,
        action: suspend () -> Unit
    ) {
        if (_uiState.value.isSubmitting) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isSubmitting = true,
                error = null,
                message = null
            )
            try {
                action()
                _uiState.value = _uiState.value.copy(
                    isSubmitting = false,
                    message = success
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isSubmitting = false,
                    error = e.message ?: fallback
                )
            }
        }
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(error = null, message = null)
    }

    override fun onCleared() {
        cyclesJob?.cancel()
        attemptsJob?.cancel()
        super.onCleared()
    }
}

class RentViewModelFactory(
    private val repository: RentRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(RentViewModel::class.java)) {
            return RentViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
