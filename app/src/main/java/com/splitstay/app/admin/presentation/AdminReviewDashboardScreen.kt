package com.splitstay.app.admin.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.HomeWork
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splitstay.app.kyc.data.KycApplication

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminReviewDashboardScreen(
    applications: List<KycApplication>,
    isLoading: Boolean,
    errorMessage: String?,
    onApprove: (String) -> Unit,
    onReject: (String, String) -> Unit,
    onRefresh: () -> Unit = {}
) {
    var selectedOwnerId by remember { mutableStateOf<String?>(null) }
    var rejectionReason by remember { mutableStateOf("") }

    PullToRefreshBox(
        isRefreshing = isLoading,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize()
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                Icons.Outlined.AdminPanelSettings,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp)
            )
            Column {
                Text("Owner KYC Review", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text("Live applications from Firestore", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Spacer(Modifier.height(20.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(18.dp)) {
                Text("Pending applications", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                Text(applications.size.toString(), color = MaterialTheme.colorScheme.onSurface, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (errorMessage != null) {
            Spacer(Modifier.height(16.dp))
            Text(errorMessage, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            Text(
                "Admin access requires an administrator profile provisioned by the project owner.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
        }

        if (isLoading && applications.isEmpty()) {
            Spacer(Modifier.height(28.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (applications.isEmpty()) {
            Spacer(Modifier.height(28.dp))
            Text("No pending applications.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Spacer(Modifier.height(20.dp))
            applications.forEach { item ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(Modifier.padding(18.dp)) {
                        Text(item.propertyName, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        Text(item.ownerName, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        Spacer(Modifier.height(12.dp))
                        Detail("Email", item.email)
                        Detail("Phone", item.phoneNumber)
                        Detail("Property type", item.propertyType)
                        Detail("Address", item.propertyAddress)
                        Detail("City / PIN", "${item.city} - ${item.pincode}")
                        Detail("Identity type", item.identityType)
                        Detail("Selected identity file", if (item.documentSelected) "Selected on owner's device" else "Not selected")
                        Detail("Property photos", "${item.propertyPhotoCount} selected on owner's device")

                        Spacer(Modifier.height(12.dp))
                        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(10.dp)) {
                            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.Description, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                                Text(
                                    "Files are not uploaded. This screen contains application metadata only; verify documents separately before approving.",
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = { onApprove(item.ownerId) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Text("Approve owner")
                        }
                        OutlinedButton(
                            onClick = {
                                selectedOwnerId = item.ownerId
                                rejectionReason = ""
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Reject application")
                        }
                    }
                }
            }
        }
    }

    if (selectedOwnerId != null) {
        AlertDialog(
            onDismissRequest = { selectedOwnerId = null },
            title = { Text("Reject owner application") },
            text = {
                OutlinedTextField(
                    value = rejectionReason,
                    onValueChange = { rejectionReason = it.take(300) },
                    label = { Text("Reason (3–300 characters)") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3
                )
            },
            confirmButton = {
                TextButton(
                    enabled = rejectionReason.trim().length in 3..300,
                    onClick = {
                        onReject(selectedOwnerId!!, rejectionReason.trim())
                        selectedOwnerId = null
                    }
                ) { Text("Confirm rejection") }
            },
            dismissButton = {
                TextButton(onClick = { selectedOwnerId = null }) { Text("Cancel") }
            }
        )
    }
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.weight(0.9f))
        Text(value.ifBlank { "—" }, color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, modifier = Modifier.weight(1.1f))
    }
}
