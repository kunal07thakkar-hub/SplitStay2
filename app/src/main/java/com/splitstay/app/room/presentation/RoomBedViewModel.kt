
package com.splitstay.app.room.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splitstay.app.room.data.Bed
import com.splitstay.app.room.data.BedDraft
import com.splitstay.app.room.data.BedStatus
import com.splitstay.app.room.data.Room
import com.splitstay.app.room.data.RoomDraft
import com.splitstay.app.room.data.RoomBedRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class RoomBedViewModel(
    private val repository: RoomBedRepository
) : ViewModel() {

    data class OwnerDashboardBedCounts(
        val available: Int = 0,
        val occupied: Int = 0,
        val isLoading: Boolean = false,
        val error: String? = null
    )

    private val _ownerDashboardBedCounts = MutableStateFlow(OwnerDashboardBedCounts())
    val ownerDashboardBedCounts: StateFlow<OwnerDashboardBedCounts> =
        _ownerDashboardBedCounts.asStateFlow()

    private var dashboardCountsJob: Job? = null
    private var dashboardCountsPropertyIds: Set<String> = emptySet()

    fun loadOwnerDashboardBedCounts(propertyIds: List<String>) {
        val requestedIds = propertyIds.toSet()
        if (requestedIds == dashboardCountsPropertyIds &&
            dashboardCountsJob?.isActive != true &&
            _ownerDashboardBedCounts.value.error == null &&
            !_ownerDashboardBedCounts.value.isLoading
        ) return
        dashboardCountsJob?.cancel()
        dashboardCountsPropertyIds = requestedIds
        if (propertyIds.isEmpty()) {
            _ownerDashboardBedCounts.value = OwnerDashboardBedCounts()
            return
        }
        dashboardCountsJob = viewModelScope.launch {
            _ownerDashboardBedCounts.value = _ownerDashboardBedCounts.value.copy(
                isLoading = true,
                error = null
            )
            try {
                val (available, occupied) =
                    repository.getOwnerDashboardBedCounts(propertyIds)
                _ownerDashboardBedCounts.value = OwnerDashboardBedCounts(
                    available = available,
                    occupied = occupied
                )
            } catch (exception: Exception) {
                _ownerDashboardBedCounts.value = _ownerDashboardBedCounts.value.copy(
                    isLoading = false,
                    error = exception.localizedMessage ?: "Unable to load bed totals."
                )
            }
        }
    }

    // ---------------------------------------------------------
    // OWNER STATE
    // ---------------------------------------------------------

    private val _rooms =
        MutableStateFlow<List<Room>>(emptyList())

    val rooms: StateFlow<List<Room>> =
        _rooms.asStateFlow()

    private val _beds =
        MutableStateFlow<List<Bed>>(emptyList())

    val beds: StateFlow<List<Bed>> =
        _beds.asStateFlow()

    private val _isLoading = MutableStateFlow(false)

    val isLoading: StateFlow<Boolean> =
        _isLoading.asStateFlow()

    private val _isSaving = MutableStateFlow(false)

    val isSaving: StateFlow<Boolean> =
        _isSaving.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)

    val error: StateFlow<String?> =
        _error.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)

    val message: StateFlow<String?> =
        _message.asStateFlow()

    // ---------------------------------------------------------
    // STUDENT STATE
    // ---------------------------------------------------------

    private val _studentRooms =
        MutableStateFlow<List<Room>>(emptyList())

    val studentRooms: StateFlow<List<Room>> =
        _studentRooms.asStateFlow()

    private val _studentBeds =
        MutableStateFlow<List<Bed>>(emptyList())

    val studentBeds: StateFlow<List<Bed>> =
        _studentBeds.asStateFlow()

    private val _isStudentLoading = MutableStateFlow(false)

    val isStudentLoading: StateFlow<Boolean> =
        _isStudentLoading.asStateFlow()

    private val _studentError = MutableStateFlow<String?>(null)

    val studentError: StateFlow<String?> =
        _studentError.asStateFlow()

    // ---------------------------------------------------------
    // OBSERVER JOBS
    // ---------------------------------------------------------

    private var roomsJob: Job? = null
    private var bedsJob: Job? = null

    private var studentRoomsJob: Job? = null
    private var studentBedsJob: Job? = null

    private var observedOwnerPropertyId: String? = null
    private var observedOwnerRoomId: String? = null

    private var observedStudentPropertyId: String? = null
    private var observedStudentRoomId: String? = null

    // ---------------------------------------------------------
    // OWNER: OBSERVE ROOMS
    // ---------------------------------------------------------

    fun observeRooms(propertyId: String) {
        if (
            roomsJob?.isActive == true &&
            observedOwnerPropertyId == propertyId
        ) {
            return
        }

        roomsJob?.cancel()
        bedsJob?.cancel()

        observedOwnerPropertyId = propertyId
        observedOwnerRoomId = null

        _rooms.value = emptyList()
        _beds.value = emptyList()
        _error.value = null
        _isLoading.value = true

        roomsJob = viewModelScope.launch {
            try {
                repository.observeRooms(propertyId).collect { result ->
                    _rooms.value = result
                    _isLoading.value = false
                    _error.value = null
                }
            } catch (exception: Exception) {
                _error.value =
                    exception.localizedMessage
                        ?: "Unable to load rooms."

                _isLoading.value = false
            }
        }
    }

    // ---------------------------------------------------------
    // OWNER: OBSERVE BEDS
    // ---------------------------------------------------------

    fun observeBeds(
        propertyId: String,
        roomId: String
    ) {
        if (
            bedsJob?.isActive == true &&
            observedOwnerPropertyId == propertyId &&
            observedOwnerRoomId == roomId
        ) {
            return
        }

        bedsJob?.cancel()

        observedOwnerPropertyId = propertyId
        observedOwnerRoomId = roomId

        _beds.value = emptyList()
        _error.value = null
        _isLoading.value = true

        bedsJob = viewModelScope.launch {
            try {
                repository.observeBeds(propertyId, roomId).collect { result ->
                    _beds.value = result
                    _isLoading.value = false
                    _error.value = null
                }
            } catch (exception: Exception) {
                _error.value =
                    exception.localizedMessage
                        ?: "Unable to load beds."

                _isLoading.value = false
            }
        }
    }

    // ---------------------------------------------------------
    // OWNER: MANUAL REFRESH
    // ---------------------------------------------------------

    fun refreshOwnerRooms(propertyId: String) {
        roomsJob?.cancel()
        roomsJob = null
        observedOwnerPropertyId = null
        observeRooms(propertyId)
    }

    fun refreshOwnerBeds(
        propertyId: String,
        roomId: String
    ) {
        bedsJob?.cancel()
        bedsJob = null
        observedOwnerPropertyId = null
        observedOwnerRoomId = null
        observeBeds(propertyId, roomId)
    }

    // ---------------------------------------------------------
    // STUDENT: OBSERVE ROOMS
    // ---------------------------------------------------------

    fun observeStudentRooms(propertyId: String) {
        if (
            studentRoomsJob?.isActive == true &&
            observedStudentPropertyId == propertyId
        ) {
            return
        }

        studentRoomsJob?.cancel()
        studentBedsJob?.cancel()

        observedStudentPropertyId = propertyId
        observedStudentRoomId = null

        _studentRooms.value = emptyList()
        _studentBeds.value = emptyList()
        _studentError.value = null
        _isStudentLoading.value = true

        studentRoomsJob = viewModelScope.launch {
            try {
                repository.observeStudentRooms(propertyId).collect { result ->
                    _studentRooms.value = result
                    _isStudentLoading.value = false
                    _studentError.value = null
                }
            } catch (exception: Exception) {
                _studentError.value =
                    exception.localizedMessage
                        ?: "Unable to load available rooms."

                _isStudentLoading.value = false
            }
        }
    }

    // ---------------------------------------------------------
    // STUDENT: OBSERVE BEDS
    // ---------------------------------------------------------

    fun observeStudentBeds(
        propertyId: String,
        roomId: String
    ) {
        if (
            studentBedsJob?.isActive == true &&
            observedStudentPropertyId == propertyId &&
            observedStudentRoomId == roomId
        ) {
            return
        }

        studentBedsJob?.cancel()

        observedStudentPropertyId = propertyId
        observedStudentRoomId = roomId

        _studentBeds.value = emptyList()
        _studentError.value = null
        _isStudentLoading.value = true

        studentBedsJob = viewModelScope.launch {
            try {
                repository.observeStudentBeds(
                    propertyId,
                    roomId
                ).collect { result ->
                    _studentBeds.value = result
                    _isStudentLoading.value = false
                    _studentError.value = null
                }
            } catch (exception: Exception) {
                _studentError.value =
                    exception.localizedMessage
                        ?: "Unable to load bed availability."

                _isStudentLoading.value = false
            }
        }
    }

    // ---------------------------------------------------------
    // STUDENT: MANUAL REFRESH
    // ---------------------------------------------------------

    fun retryStudentRooms(propertyId: String) {
        studentRoomsJob?.cancel()
        studentRoomsJob = null
        observedStudentPropertyId = null
        observeStudentRooms(propertyId)
    }

    fun retryStudentBeds(
        propertyId: String,
        roomId: String
    ) {
        studentBedsJob?.cancel()
        studentBedsJob = null
        observedStudentPropertyId = null
        observedStudentRoomId = null
        observeStudentBeds(propertyId, roomId)
    }

    fun refreshStudentRooms(propertyId: String) {
        retryStudentRooms(propertyId)
    }

    fun refreshStudentBeds(
        propertyId: String,
        roomId: String
    ) {
        retryStudentBeds(propertyId, roomId)
    }

    // ---------------------------------------------------------
    // OWNER ACTIONS
    // ---------------------------------------------------------

    fun addRoom(
        propertyId: String,
        draft: RoomDraft
    ) {
        performSave {
            repository.addRoom(propertyId, draft)
        }
    }

    fun updateRoom(
        propertyId: String,
        room: Room,
        draft: RoomDraft
    ) {
        performSave {
            repository.updateRoom(propertyId, room, draft)
        }
    }

    fun deleteRoom(
        propertyId: String,
        roomId: String
    ) {
        performSave {
            repository.deleteRoom(propertyId, roomId)
        }
    }

    fun addBed(
        propertyId: String,
        roomId: String,
        draft: BedDraft
    ) {
        performSave {
            repository.addBed(propertyId, roomId, draft)
        }
    }

    fun updateBedStatus(
        propertyId: String,
        roomId: String,
        bedId: String,
        status: BedStatus
    ) {
        performSave {
            repository.updateBedStatus(
                propertyId,
                roomId,
                bedId,
                status
            )
        }
    }

    fun deleteBed(
        propertyId: String,
        roomId: String,
        bedId: String
    ) {
        performSave {
            repository.deleteBed(propertyId, roomId, bedId)
        }
    }

    // ---------------------------------------------------------
    // SAVE HANDLING
    // ---------------------------------------------------------

    private fun performSave(
        action: suspend () -> Unit
    ) {
        if (_isSaving.value) return

        viewModelScope.launch {
            _isSaving.value = true
            _error.value = null
            _message.value = null

            try {
                action()

                // Firestore snapshot listeners will publish the
                // updated room or bed lists automatically.
                _message.value = "Changes saved successfully."

            } catch (exception: Exception) {
                _error.value =
                    exception.localizedMessage
                        ?: "Something went wrong."

            } finally {
                _isSaving.value = false
            }
        }
    }

    // ---------------------------------------------------------
    // CLEAR MESSAGES
    // ---------------------------------------------------------

    fun clearMessages() {
        _error.value = null
        _message.value = null
    }

    // ---------------------------------------------------------
    // CLEANUP
    // ---------------------------------------------------------

    override fun onCleared() {
        roomsJob?.cancel()
        bedsJob?.cancel()
        studentRoomsJob?.cancel()
        studentBedsJob?.cancel()

        super.onCleared()
    }
}
