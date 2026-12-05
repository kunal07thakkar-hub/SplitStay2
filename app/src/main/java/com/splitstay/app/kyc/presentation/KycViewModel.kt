package com.splitstay.app.kyc.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splitstay.app.kyc.data.KycApplication
import com.splitstay.app.kyc.data.KycRepository
import com.splitstay.app.kyc.data.LocalKycRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class KycViewModel(
    private val localRepository: LocalKycRepository,
    private val cloudRepository: KycRepository
) : ViewModel() {

    private val _application = MutableStateFlow(
        localRepository.get(cloudRepository.currentUid) ?: KycApplication()
    )
    val application: StateFlow<KycApplication> = _application.asStateFlow()

    private val _pendingApplications =
        MutableStateFlow<List<KycApplication>>(emptyList())
    val pendingApplications: StateFlow<List<KycApplication>> =
        _pendingApplications.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _submissionComplete = MutableStateFlow(false)
    val submissionComplete: StateFlow<Boolean> =
        _submissionComplete.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var ownerApplicationJob: Job? = null
    private var pendingApplicationsJob: Job? = null

    fun saveDraft(application: KycApplication) {
        val draft = application.copy(status = "DRAFT")
        localRepository.save(draft, cloudRepository.currentUid)
        _application.value = draft
    }

    fun observeMyApplication() {
        if (ownerApplicationJob?.isActive == true) return
        ownerApplicationJob = viewModelScope.launch {
            _isLoading.value = true
            try {
                cloudRepository.observeMyApplication().collect { remote ->
                    if (remote != null) {
                        _application.value = remote
                        localRepository.save(remote, cloudRepository.currentUid)
                    }
                    _isLoading.value = false
                }
            } catch (exception: Exception) {
                _errorMessage.value = exception.localizedMessage
                    ?: "Could not load your owner application."
                _isLoading.value = false
            }
        }
    }

    fun observePendingApplications() {
        if (pendingApplicationsJob?.isActive == true) return
        pendingApplicationsJob = viewModelScope.launch {
            _isLoading.value = true
            try {
                cloudRepository.observePendingApplications().collect {
                    _pendingApplications.value = it
                    _isLoading.value = false
                    _errorMessage.value = null
                }
            } catch (exception: Exception) {
                _errorMessage.value = exception.localizedMessage
                    ?: "Could not load pending owner applications."
                _isLoading.value = false
            }
        }
    }

    fun submitForReview(application: KycApplication) {
        if (_isSubmitting.value) return
        viewModelScope.launch {
            _isSubmitting.value = true
            _errorMessage.value = null
            _submissionComplete.value = false
            try {
                val submitted = cloudRepository.submit(application)
                localRepository.save(submitted, cloudRepository.currentUid)
                _application.value = submitted
                _submissionComplete.value = true
            } catch (exception: Exception) {
                _errorMessage.value = exception.localizedMessage
                    ?: "Could not submit your owner application."
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    fun clearSubmissionComplete() {
        _submissionComplete.value = false
    }

    fun reviewApplication(ownerId: String, approved: Boolean, reason: String = "") {
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                cloudRepository.review(ownerId, approved, reason)
            } catch (exception: Exception) {
                _errorMessage.value = exception.localizedMessage
                    ?: "Could not update the application review."
            }
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }
}
