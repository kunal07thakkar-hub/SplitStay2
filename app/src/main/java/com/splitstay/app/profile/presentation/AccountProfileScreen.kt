package com.splitstay.app.profile.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Person
import androidx.activity.compose.BackHandler
import android.app.Activity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountProfileScreen(
    roleLabel: String,
    fullName: String,
    email: String,
    phoneNumber: String,
    accountStatus: String,
    propertyName: String = "",
    ownerUpiId: String = "",
    ownerPayeeName: String = "",
    ownerQrImageUrl: String = "",
    isLoadingOwnerUpi: Boolean = false,
    isRefreshing: Boolean = false,
    isSavingOwnerUpi: Boolean = false,
    ownerUpiError: String? = null,
    onSaveOwnerUpi: (String, String, String) -> Unit = { _, _, _ -> },
    isSaving: Boolean = false,
    message: String? = null,
    errorMessage: String? = null,
    onSaveProfile: (String) -> Unit,
    onResetPassword: () -> Unit,
    onContactAdmin: () -> Unit,
    onAboutUs: () -> Unit,
    onPrivacyPolicy: () -> Unit,
    onTerms: () -> Unit,
    onLogout: () -> Unit,
    onBack: () -> Unit,
    onRefresh: () -> Unit = {}
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var showLogoutConfirmation by rememberSaveable { mutableStateOf(false) }
    var showPasswordConfirmation by rememberSaveable { mutableStateOf(false) }
    var infoDialog by rememberSaveable { mutableStateOf<String?>(null) }
    var editedName by remember(fullName) { mutableStateOf(fullName) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Account") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {}
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { insets ->
        PullToRefreshBox(
            isRefreshing = isRefreshing || isLoadingOwnerUpi,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(insets)
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Icon(
                    Icons.Default.Person,
                    contentDescription = "Profile",
                    modifier = Modifier.padding(22.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = fullName.ifBlank { roleLabel },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = roleLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(20.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(15.dp)
                ) {
                    Text("Personal information", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    ProfileValue("Full name", fullName.ifBlank { "Not provided" })
                    ProfileValue("Email address", email.ifBlank { "Not available" })
                    ProfileValue("Mobile number", phoneNumber.ifBlank { "Not provided" })
                    ProfileValue("Account type", roleLabel)
                    ProfileValue("Account status", accountStatus.ifBlank { "Not available" })
                    if (propertyName.isNotBlank()) ProfileValue("Property", propertyName)
                    TextButton(onClick = { editing = true }) {
                        Icon(Icons.Default.Edit, contentDescription = null)
                        Text("  Edit personal details")
                    }
                }
            }

            if (!message.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(message, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
            }
            if (!errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            if (roleLabel == "Property Owner") {
                Spacer(Modifier.height(18.dp))
                OwnerPaymentProfileCard(
                    upiId = ownerUpiId,
                    payeeName = ownerPayeeName,
                    qrImageUrl = ownerQrImageUrl,
                    isLoading = isLoadingOwnerUpi,
                    isSaving = isSavingOwnerUpi,
                    error = ownerUpiError,
                    onSave = onSaveOwnerUpi
                )
            }

            Spacer(Modifier.height(18.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    Text("Account & support", modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    ProfileAction("Reset password", "Send a reset link to your email", onClick = { showPasswordConfirmation = true })
                    ProfileAction("Contact admin", "Contact SplitStay support", onClick = onContactAdmin)
                    Divider()
                    ProfileAction("About us", "About SplitStay", onClick = { infoDialog = "about" })
                    ProfileAction("Privacy policy", "Your account and data", onClick = { infoDialog = "privacy" })
                    ProfileAction("Terms and conditions", "Rules for using SplitStay", onClick = { infoDialog = "terms" })
                }
            }

            Spacer(Modifier.height(18.dp))
            Button(
                onClick = { showLogoutConfirmation = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Logout, contentDescription = null)
                Text("  Log out")
            }
            Spacer(Modifier.height(20.dp))
        }
        }
    }

    if (editing) {
        AlertDialog(
            onDismissRequest = { if (!isSaving) editing = false },
            title = { Text("Edit personal details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editedName,
                        onValueChange = { editedName = it },
                        label = { Text("Full name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Email address and mobile number are locked and cannot be changed at this time. Use password reset for credential recovery.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !isSaving && editedName.isNotBlank(),
                    onClick = {
                        onSaveProfile(editedName.trim())
                        editing = false
                    }
                ) { Text(if (isSaving) "Saving…" else "Save") }
            },
            dismissButton = {
                TextButton(enabled = !isSaving, onClick = { editing = false }) { Text("Cancel") }
            }
        )
    }

    if (showLogoutConfirmation) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirmation = false },
            title = { Text("Log out of SplitStay?") },
            text = { Text("You will need to sign in again to access your account.") },
            confirmButton = {
                TextButton(onClick = {
                    showLogoutConfirmation = false
                    onLogout()
                }) { Text("Log out") }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirmation = false }) { Text("Cancel") }
            }
        )
    }

    if (showPasswordConfirmation) {
        AlertDialog(
            onDismissRequest = { showPasswordConfirmation = false },
            title = { Text("Reset password") },
            text = { Text("We will send a secure password-reset link to $email.") },
            confirmButton = {
                TextButton(onClick = {
                    showPasswordConfirmation = false
                    onResetPassword()
                }) { Text("Send email") }
            },
            dismissButton = {
                TextButton(onClick = { showPasswordConfirmation = false }) { Text("Cancel") }
            }
        )
    }

    val infoTitle = when (infoDialog) {
        "about" -> "About SplitStay"
        "privacy" -> "Privacy policy"
        "terms" -> "Terms and conditions"
        else -> null
    }
    if (infoTitle != null) {
        val infoText = when (infoDialog) {
            "about" -> """
                SplitStay helps students find PGs and hostels, request a bed, and keep track of bookings and rent.

                Owners can publish properties, manage rooms and beds, review requests, and track residents.
            """.trimIndent()
            "privacy" -> """
                Information collected
                • Account details: name, email and phone.
                • Property, booking, rent and payment-reference records.

                How it is used
                • To run accounts, property listings, bookings and payment verification.

                Keep payment credentials private. Never share passwords, UPI PINs or bank logins. Contact the SplitStay administrator for data questions.
            """.trimIndent()
            else -> """
                Bookings and payments
                • Provide accurate account and property details.
                • The ₹1,000 token is non-refundable once paid and is credited toward rent as shown in the app.

                Stay
                • Minimum stay: one month.
                • Move-out notice: one month.

                Owners
                • Keep property listings and resident records accurate.
                • Verify bank or UPI payments before marking them paid.
            """.trimIndent()
        }
        AlertDialog(
            onDismissRequest = { infoDialog = null },
            title = { Text(infoTitle) },
            text = { Text(infoText, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = { infoDialog = null }) { Text("Close") }
            }
        )
    }
}


@Composable
private fun OwnerPaymentProfileCard(
    upiId: String,
    payeeName: String,
    qrImageUrl: String,
    isLoading: Boolean,
    isSaving: Boolean,
    error: String?,
    onSave: (String, String, String) -> Unit
) {
    var editedUpiId by remember(upiId) { mutableStateOf(upiId) }
    var editedPayeeName by remember(payeeName) { mutableStateOf(payeeName) }
    var editedQrUrl by remember(qrImageUrl) { mutableStateOf(qrImageUrl) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("UPI payment details", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Students use these details to pay the booking token. Verify every payment in your bank or UPI app.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (upiId.isNotBlank()) {
                Text("Current UPI ID: $upiId", style = MaterialTheme.typography.bodyMedium)
                Text("Payee: ${payeeName.ifBlank { "Not provided" }}", style = MaterialTheme.typography.bodyMedium)
            } else {
                Text("No UPI details saved yet.", color = MaterialTheme.colorScheme.error)
            }
            OutlinedTextField(
                value = editedUpiId,
                onValueChange = { editedUpiId = it },
                label = { Text("UPI ID") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = editedPayeeName,
                onValueChange = { editedPayeeName = it },
                label = { Text("Payee name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = editedQrUrl,
                onValueChange = { editedQrUrl = it },
                label = { Text("QR image URL (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (isLoading) CircularProgressIndicator()
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = { onSave(editedUpiId.trim(), editedPayeeName.trim(), editedQrUrl.trim()) },
                enabled = !isSaving && editedUpiId.isNotBlank() && editedPayeeName.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isSaving) "Saving…" else "Save payment details")
            }
        }
    }
}

@Composable
private fun ProfileAction(title: String, subtitle: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        shape = RoundedCornerShape(10.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ProfileValue(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}


/**
 * The dashboard is the root of each signed-in role's working session.
 * Hardware/gesture Back must exit the activity instead of revealing role selection.
 */
@Composable
fun DashboardExitHandler(
    onExitRequestAvailable: ((() -> Unit) -> Unit)? = null
) {
    var showExitDialog by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val requestExit = remember { { showExitDialog = true } }

    SideEffect {
        onExitRequestAvailable?.invoke(requestExit)
    }

    BackHandler(enabled = true) {
        requestExit()
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text("Want to close SplitStay?") },
            text = { Text("Are you sure you want to quit the app?") },
            confirmButton = {
                TextButton(onClick = {
                    showExitDialog = false
                    (context as? Activity)?.finishAffinity()
                }) { Text("Quit") }
            },
            dismissButton = {
                TextButton(onClick = { showExitDialog = false }) { Text("No") }
            }
        )
    }
}
