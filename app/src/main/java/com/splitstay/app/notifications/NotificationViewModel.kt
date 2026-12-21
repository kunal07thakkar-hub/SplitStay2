package com.splitstay.app.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class NotificationViewModel(
    private val repository: NotificationRepository
) : ViewModel() {
    private val _notifications = MutableStateFlow<List<SplitStayNotification>>(emptyList())
    val notifications: StateFlow<List<SplitStayNotification>> = _notifications.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    private var observationJob: Job? = null

    fun observe() {
        observationJob?.cancel()
        _notifications.value = emptyList()
        observationJob = viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            try {
                repository.observeNotifications().collect {
                    _notifications.value = it
                    _isLoading.value = false
                }
            } catch (exception: Exception) {
                _error.value = exception.localizedMessage ?: "Could not load notifications."
                _isLoading.value = false
            }
        }
    }

    fun markRead(notificationId: String) {
        viewModelScope.launch {
            runCatching { repository.markRead(notificationId) }
                .onFailure { _actionError.value = it.localizedMessage ?: "Could not update notification." }
        }
    }

    fun markAllRead() {
        viewModelScope.launch {
            runCatching { repository.markAllRead() }
                .onFailure { _actionError.value = it.localizedMessage ?: "Could not update notifications." }
        }
    }

    override fun onCleared() {
        observationJob?.cancel()
        super.onCleared()
    }
}
