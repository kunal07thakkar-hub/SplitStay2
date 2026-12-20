
package com.splitstay.app.auth.presentation

import android.content.Context
import com.google.firebase.FirebaseApp

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splitstay.app.auth.data.FirebaseAuthRepository
import com.splitstay.app.data.remote.FirestoreUserRepository
import com.splitstay.app.data.remote.UserProfile
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

enum class AccountRole {
    STUDENT,
    OWNER
}

data class RegistrationDraft(
    val role: AccountRole,
    val fullName: String,
    val email: String,
    val mobileNumber: String,
    val propertyName: String? = null
)

sealed interface AuthUiState {
    data object Idle : AuthUiState
    data object Loading : AuthUiState
    data object VerificationEmailSent : AuthUiState
    data object EmailVerificationRequired : AuthUiState
    data object EmailVerified : AuthUiState
    data object StudentProfileReady : AuthUiState
    data object OwnerKycRequired : AuthUiState
    data object OwnerPendingApproval : AuthUiState
    data object OwnerProfileReady : AuthUiState
    data object AdminReady : AuthUiState
    data class Error(val message: String) : AuthUiState
}

class AuthViewModel(
    private val repository: FirebaseAuthRepository =
        FirebaseAuthRepository(),
    private val userRepository: FirestoreUserRepository =
        FirestoreUserRepository()
) : ViewModel() {

    private val _uiState =
        MutableStateFlow<AuthUiState>(AuthUiState.Idle)

    val uiState: StateFlow<AuthUiState> =
        _uiState.asStateFlow()

    private val _registrationDraft =
        MutableStateFlow<RegistrationDraft?>(null)

    val registrationDraft: StateFlow<RegistrationDraft?> =
        _registrationDraft.asStateFlow()

    val currentUserEmail: String?
        get() = repository.currentUser?.email

    private val _studentProfile =
        MutableStateFlow<UserProfile?>(null)

    val studentProfile: StateFlow<UserProfile?> =
        _studentProfile.asStateFlow()

    private val _isStudentProfileLoading =
        MutableStateFlow(false)

    val isStudentProfileLoading: StateFlow<Boolean> =
        _isStudentProfileLoading.asStateFlow()

    private val _studentProfileError =
        MutableStateFlow<String?>(null)

    val studentProfileError: StateFlow<String?> =
        _studentProfileError.asStateFlow()

    private val _ownerProfile =
        MutableStateFlow<UserProfile?>(null)

    val ownerProfile: StateFlow<UserProfile?> =
        _ownerProfile.asStateFlow()

    private val _isOwnerProfileLoading =
        MutableStateFlow(false)

    val isOwnerProfileLoading: StateFlow<Boolean> =
        _isOwnerProfileLoading.asStateFlow()

    private val _ownerProfileError =
        MutableStateFlow<String?>(null)

    val ownerProfileError: StateFlow<String?> =
        _ownerProfileError.asStateFlow()

    private val _isProfileUpdating = MutableStateFlow(false)
    val isProfileUpdating: StateFlow<Boolean> = _isProfileUpdating.asStateFlow()

    private val _profileUpdateMessage = MutableStateFlow<String?>(null)
    val profileUpdateMessage: StateFlow<String?> = _profileUpdateMessage.asStateFlow()

    private val _profileUpdateError = MutableStateFlow<String?>(null)
    val profileUpdateError: StateFlow<String?> = _profileUpdateError.asStateFlow()

    private var studentProfileJob: Job? = null
    private var ownerProfileJob: Job? = null

    // Registration metadata is persisted so an interrupted email-verification
    // step can resume after the app is closed. Passwords are never stored.
    private val registrationPreferences by lazy {
        FirebaseApp.getInstance().applicationContext.getSharedPreferences(
            "splitstay_registration",
            Context.MODE_PRIVATE
        )
    }

    private fun persistRegistrationDraft(draft: RegistrationDraft) {
        registrationPreferences.edit()
            .putString("role", draft.role.name)
            .putString("fullName", draft.fullName)
            .putString("email", draft.email)
            .putString("mobileNumber", draft.mobileNumber)
            .putString("propertyName", draft.propertyName)
            .apply()
    }

    private fun restoreRegistrationDraft(): RegistrationDraft? {
        val preferences = registrationPreferences
        val roleValue = preferences.getString("role", null) ?: return null
        val role = runCatching { AccountRole.valueOf(roleValue) }.getOrNull() ?: return null
        val fullName = preferences.getString("fullName", null) ?: return null
        val email = preferences.getString("email", null) ?: return null
        val mobile = preferences.getString("mobileNumber", null) ?: return null
        return RegistrationDraft(
            role = role,
            fullName = fullName,
            email = email,
            mobileNumber = mobile,
            propertyName = preferences.getString("propertyName", null)
        )
    }

    private fun clearRegistrationDraft() {
        registrationPreferences.edit().clear().apply()
        _registrationDraft.value = null
    }

    /**
     * Starts a continuous listener for the signed-in student's profile.
     *
     * The existing navigation graph can keep calling this method.
     * It no longer performs only a one-time Firestore read.
     */
    fun loadStudentProfile() {
        val user = repository.currentUser

        if (user == null) {
            _studentProfileError.value = "Please sign in again."
            _studentProfile.value = null
            return
        }

        if (studentProfileJob?.isActive == true) return

        studentProfileJob = viewModelScope.launch {
            _isStudentProfileLoading.value = true
            _studentProfileError.value = null

            try {
                user.reload()

                val refreshedUser = repository.currentUser
                    ?: throw IllegalStateException(
                        "Please sign in again."
                    )

                if (!refreshedUser.isEmailVerified) {
                    throw IllegalStateException(
                        "Please verify your email first."
                    )
                }

                refreshedUser.getIdToken(true).await()

                userRepository.observeUserProfile(refreshedUser.uid)
                    .collect { profile ->

                        when {
                            profile == null -> {
                                _studentProfile.value = null
                                _studentProfileError.value =
                                    "Student profile not found."
                            }

                            profile.role != "STUDENT" -> {
                                _studentProfile.value = null
                                _studentProfileError.value =
                                    "This account is not a student account."
                            }

                            profile.accountStatus != "ACTIVE" -> {
                                _studentProfile.value = null
                                _studentProfileError.value =
                                    "Your student account is not active."
                            }

                            else -> {
                                _studentProfile.value = profile
                                _studentProfileError.value = null
                            }
                        }

                        _isStudentProfileLoading.value = false
                    }

            } catch (exception: Exception) {
                _studentProfileError.value =
                    exception.localizedMessage
                        ?: "Could not observe your profile."

                _isStudentProfileLoading.value = false
            }
        }
    }

    /**
     * Starts a continuous listener for the signed-in owner's profile.
     * Owner profile changes, including approval status changes, are
     * received while the listener is active.
     */
    fun loadOwnerProfile() {
        val user = repository.currentUser

        if (user == null) {
            _ownerProfileError.value = "Please sign in again."
            _ownerProfile.value = null
            return
        }

        if (ownerProfileJob?.isActive == true) return

        ownerProfileJob = viewModelScope.launch {
            _isOwnerProfileLoading.value = true
            _ownerProfileError.value = null

            try {
                user.reload()

                val refreshedUser = repository.currentUser
                    ?: throw IllegalStateException(
                        "Please sign in again."
                    )

                if (!refreshedUser.isEmailVerified) {
                    throw IllegalStateException(
                        "Please verify your email first."
                    )
                }

                refreshedUser.getIdToken(true).await()

                userRepository.observeUserProfile(refreshedUser.uid)
                    .collect { profile ->

                        when {
                            profile == null -> {
                                _ownerProfile.value = null
                                _ownerProfileError.value =
                                    "Owner profile not found."
                            }

                            profile.role != "OWNER" -> {
                                _ownerProfile.value = null
                                _ownerProfileError.value =
                                    "This account is not an owner account."
                            }

                            profile.accountStatus != "APPROVED" -> {
                                _ownerProfile.value = null
                                _ownerProfileError.value =
                                    when (profile.accountStatus) {
                                        "PENDING_KYC" ->
                                            "Your owner KYC is pending."

                                        "PENDING_APPROVAL" ->
                                            "Your owner account is awaiting approval."

                                        else ->
                                            "Your owner account is not approved."
                                    }
                            }

                            else -> {
                                _ownerProfile.value = profile
                                _ownerProfileError.value = null
                            }
                        }

                        _isOwnerProfileLoading.value = false
                    }

            } catch (exception: Exception) {
                _ownerProfileError.value =
                    exception.localizedMessage
                        ?: "Could not observe your owner profile."

                _isOwnerProfileLoading.value = false
            }
        }
    }

    /**
     * Stops profile listeners when the signed-in account changes.
     * Call this when implementing an explicit logout/account switch.
     */
    fun stopProfileObservers() {
        studentProfileJob?.cancel()
        studentProfileJob = null

        ownerProfileJob?.cancel()
        ownerProfileJob = null

        _studentProfile.value = null
        _ownerProfile.value = null

        _studentProfileError.value = null
        _ownerProfileError.value = null
    }

    fun updatePersonalDetails(fullName: String) {
        if (_isProfileUpdating.value) return
        viewModelScope.launch {
            _isProfileUpdating.value = true
            _profileUpdateMessage.value = null
            _profileUpdateError.value = null
            try {
                val updated = userRepository.updatePersonalDetails(fullName)
                if (updated.role == "STUDENT") _studentProfile.value = updated
                if (updated.role == "OWNER") _ownerProfile.value = updated
                repository.currentUser?.updateProfile(
                    com.google.firebase.auth.UserProfileChangeRequest.Builder()
                        .setDisplayName(updated.fullName)
                        .build()
                )?.await()
                _profileUpdateMessage.value = "Profile updated successfully."
            } catch (exception: Exception) {
                _profileUpdateError.value = exception.localizedMessage
                    ?: "Could not update your profile. Please try again."
            } finally {
                _isProfileUpdating.value = false
            }
        }
    }

    fun sendPasswordResetEmail() {
        val email = currentUserEmail
        if (email.isNullOrBlank()) {
            _profileUpdateError.value = "No email address is available for this account."
            return
        }
        viewModelScope.launch {
            _profileUpdateMessage.value = null
            _profileUpdateError.value = null
            try {
                repository.sendPasswordResetEmail(email)
                _profileUpdateMessage.value = "Password reset link sent to $email."
            } catch (exception: Exception) {
                _profileUpdateError.value = exception.localizedMessage
                    ?: "Could not send the password reset email."
            }
        }
    }

    fun signOut() {
        stopProfileObservers()
        repository.signOut()
        _uiState.value = AuthUiState.Idle
        clearRegistrationDraft()
        _profileUpdateMessage.value = null
        _profileUpdateError.value = null
    }

    // -----------------------------------------
    // STUDENT REGISTRATION
    // -----------------------------------------

    fun registerStudent(
        fullName: String,
        email: String,
        mobile: String,
        password: String
    ) {
        register(
            role = AccountRole.STUDENT,
            fullName = fullName,
            email = email,
            mobile = mobile,
            password = password
        )
    }

    // -----------------------------------------
    // OWNER REGISTRATION
    // -----------------------------------------

    fun registerOwner(
        fullName: String,
        propertyName: String,
        email: String,
        mobile: String,
        password: String
    ) {
        register(
            role = AccountRole.OWNER,
            fullName = fullName,
            email = email,
            mobile = mobile,
            password = password,
            propertyName = propertyName
        )
    }

    // -----------------------------------------
    // COMMON REGISTRATION
    // -----------------------------------------

    private fun register(
        role: AccountRole,
        fullName: String,
        email: String,
        mobile: String,
        password: String,
        propertyName: String? = null
    ) {
        if (
            fullName.isBlank() ||
            email.isBlank() ||
            mobile.isBlank() ||
            password.isBlank() ||
            (role == AccountRole.OWNER && propertyName.isNullOrBlank())
        ) {
            _uiState.value = AuthUiState.Error(
                "Please fill in all required fields."
            )
            return
        }

        val normalizedMobile = normalizePhoneNumber(mobile)

        if (normalizedMobile == null) {
            _uiState.value = AuthUiState.Error(
                "Please enter a valid mobile number."
            )
            return
        }

        val draft = RegistrationDraft(
            role = role,
            fullName = fullName.trim(),
            email = email.trim(),
            mobileNumber = normalizedMobile,
            propertyName = propertyName?.trim()
        )

        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading

            try {
                repository.registerWithEmail(
                    fullName = draft.fullName,
                    email = draft.email,
                    password = password
                )

                _registrationDraft.value = draft
                persistRegistrationDraft(draft)
                _uiState.value = AuthUiState.VerificationEmailSent

            } catch (exception: Exception) {
                _uiState.value = AuthUiState.Error(
                    exception.localizedMessage
                        ?: "Registration failed. Please try again."
                )
            }
        }
    }

    /**
     * Restores the Firebase-persisted account after an application restart.
     * Firebase Auth keeps the credential session; this resolves the account's
     * current role and authorization status from Firestore before navigation.
     */
    fun restoreExistingSession() {
        if (_uiState.value == AuthUiState.Loading) return
        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            try {
                val user = repository.refreshCurrentUser()
                if (user == null) {
                    _uiState.value = AuthUiState.Error("No signed-in account was found.")
                    return@launch
                }
                if (!user.isEmailVerified) {
                    _registrationDraft.value = restoreRegistrationDraft()
                    _uiState.value = AuthUiState.EmailVerificationRequired
                    return@launch
                }
                user.getIdToken(true).await()
                val profile = userRepository.getUserProfile(user.uid)
                if (profile == null) {
                    val pendingDraft = restoreRegistrationDraft()
                    if (pendingDraft != null) {
                        _registrationDraft.value = pendingDraft
                        _uiState.value = AuthUiState.EmailVerified
                        return@launch
                    }
                    throw IllegalStateException(
                        "Your account profile is not complete. Please contact support."
                    )
                }
                clearRegistrationDraft()
                _uiState.value = when {
                    profile.role == "STUDENT" && profile.accountStatus == "ACTIVE" ->
                        AuthUiState.StudentProfileReady
                    profile.role == "OWNER" && profile.accountStatus == "PENDING_KYC" ->
                        AuthUiState.OwnerKycRequired
                    profile.role == "OWNER" && profile.accountStatus in listOf("PENDING_APPROVAL", "REJECTED") ->
                        AuthUiState.OwnerPendingApproval
                    profile.role == "OWNER" && profile.accountStatus == "APPROVED" ->
                        AuthUiState.OwnerProfileReady
                    profile.role == "ADMIN" && profile.accountStatus == "ACTIVE" ->
                        AuthUiState.AdminReady
                    else -> AuthUiState.Error("Your account is not currently active.")
                }
            } catch (exception: Exception) {
                _uiState.value = AuthUiState.Error(
                    exception.localizedMessage ?: "Could not restore your session. Please try again."
                )
            }
        }
    }

    // -----------------------------------------
    // LOGIN
    // -----------------------------------------

    fun login(email: String, password: String) {
        if (email.isBlank() || password.isBlank()) {
            _uiState.value = AuthUiState.Error(
                "Please enter your email and password."
            )
            return
        }

        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading

            try {
                val user = repository.loginWithEmail(
                    email = email.trim(),
                    password = password
                )

                user.reload()

                val refreshedUser = repository.currentUser
                    ?: throw IllegalStateException(
                        "Please sign in again."
                    )

                if (!refreshedUser.isEmailVerified) {
                    _uiState.value =
                        AuthUiState.EmailVerificationRequired
                    return@launch
                }

                refreshedUser.getIdToken(true).await()

                val profile = userRepository.getUserProfile(
                    refreshedUser.uid
                )

                if (profile == null) {
                    _uiState.value = AuthUiState.Error(
                        "Your profile is not completed. Please contact support."
                    )
                    return@launch
                }

                _uiState.value = when {
                    profile.role == "STUDENT" &&
                            profile.accountStatus == "ACTIVE" ->
                        AuthUiState.StudentProfileReady

                    profile.role == "OWNER" &&
                            profile.accountStatus == "PENDING_KYC" ->
                        AuthUiState.OwnerKycRequired

                    profile.role == "OWNER" &&
                            profile.accountStatus in listOf("PENDING_APPROVAL", "REJECTED") ->
                        AuthUiState.OwnerPendingApproval

                    profile.role == "OWNER" &&
                            profile.accountStatus == "APPROVED" ->
                        AuthUiState.OwnerProfileReady

                    profile.role == "ADMIN" &&
                            profile.accountStatus == "ACTIVE" ->
                        AuthUiState.AdminReady

                    else -> AuthUiState.Error(
                        "Your account is not currently active."
                    )
                }

            } catch (exception: Exception) {
                _uiState.value = AuthUiState.Error(
                    exception.localizedMessage
                        ?: "Login failed. Please try again."
                )
            }
        }
    }

    // -----------------------------------------
    // EMAIL VERIFICATION
    // -----------------------------------------

    fun checkEmailVerification() {
        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading

            try {
                val user = repository.refreshCurrentUser()

                when {
                    user == null ->
                        _uiState.value = AuthUiState.Error(
                            "Please sign in again."
                        )

                    !user.isEmailVerified ->
                        _uiState.value =
                            AuthUiState.EmailVerificationRequired

                    else -> {
                        user.getIdToken(true).await()
                        _uiState.value = AuthUiState.EmailVerified
                    }
                }

            } catch (exception: Exception) {
                _uiState.value = AuthUiState.Error(
                    exception.localizedMessage
                        ?: "Could not check email verification."
                )
            }
        }
    }

    fun resendVerificationEmail() {
        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading

            try {
                repository.resendEmailVerification()
                _uiState.value = AuthUiState.VerificationEmailSent

            } catch (exception: Exception) {
                _uiState.value = AuthUiState.Error(
                    exception.localizedMessage
                        ?: "Could not send verification email."
                )
            }
        }
    }

    // -----------------------------------------
    // COMPLETE EMAIL-VERIFIED REGISTRATION
    // -----------------------------------------

    fun completeEmailVerification() {
        val draft = _registrationDraft.value

        if (draft == null) {
            _uiState.value = AuthUiState.Error(
                "Registration details were not found. Please sign in again."
            )
            return
        }

        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading

            try {
                val user = repository.refreshCurrentUser()
                    ?: throw IllegalStateException(
                        "Please sign in again."
                    )

                if (!user.isEmailVerified) {
                    _uiState.value =
                        AuthUiState.EmailVerificationRequired
                    return@launch
                }

                user.getIdToken(true).await()

                userRepository.createUserProfile(
                    uid = user.uid,
                    fullName = draft.fullName,
                    mobileNumber = draft.mobileNumber,
                    role = draft.role.name,
                    propertyName = draft.propertyName.orEmpty()
                )

                _uiState.value = when (draft.role) {
                    AccountRole.STUDENT ->
                        AuthUiState.StudentProfileReady

                    AccountRole.OWNER ->
                        AuthUiState.OwnerKycRequired
                }

                clearRegistrationDraft()

            } catch (exception: Exception) {
                _uiState.value = AuthUiState.Error(
                    exception.localizedMessage
                        ?: "Could not create your profile."
                )
            }
        }
    }

    // -----------------------------------------
    // PHONE NUMBER NORMALIZATION
    // -----------------------------------------

    private fun normalizePhoneNumber(
        mobile: String
    ): String? {
        val cleaned = mobile.trim().replace(
            Regex("[\\s()-]"),
            ""
        )

        val normalized = when {
            cleaned.startsWith("+") -> cleaned

            cleaned.length == 10 &&
                    cleaned.all(Char::isDigit) ->
                "+91$cleaned"

            else -> return null
        }

        return normalized.takeIf {
            it.matches(Regex("^\\+[1-9][0-9]{7,14}$"))
        }
    }

    fun resetState() {
        _uiState.value = AuthUiState.Idle
    }

    override fun onCleared() {
        studentProfileJob?.cancel()
        ownerProfileJob?.cancel()
        super.onCleared()
    }
}
