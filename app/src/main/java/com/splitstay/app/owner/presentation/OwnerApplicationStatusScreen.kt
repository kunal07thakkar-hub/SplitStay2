package com.splitstay.app.owner.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splitstay.app.kyc.data.KycApplication

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerApplicationStatusScreen(
    application: KycApplication,
    isLoading: Boolean,
    errorMessage: String?,
    onRefresh: () -> Unit = {}
) {
    val status = application.status
    val approved = status == "APPROVED"
    val rejected = status == "REJECTED"
    val color = when (status) {
        "APPROVED" -> Color(0xFF28785F)
        "REJECTED" -> Color(0xFFDC2626)
        else -> MaterialTheme.colorScheme.tertiary
    }
    val title = when (status) {
        "APPROVED" -> "Application approved"
        "REJECTED" -> "Application needs changes"
        "PENDING_REVIEW" -> "Application under review"
        else -> "Complete owner verification"
    }
    val message = when (status) {
        "APPROVED" -> "Your owner account is approved. You can now manage your property."
        "REJECTED" -> "Your application was rejected. Review the reason below and contact support to resubmit."
        "PENDING_REVIEW" -> "Your application has been submitted and is being reviewed by an authorized administrator."
        else -> "Your application has not been submitted yet."
    }

    PullToRefreshBox(
        isRefreshing = isLoading,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize()
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text("Owner application", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = when {
                        approved -> Icons.Outlined.CheckCircle
                        rejected -> Icons.Outlined.Cancel
                        else -> Icons.Outlined.Schedule
                    },
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(58.dp)
                )
                Spacer(Modifier.height(14.dp))
                Text(title, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color(0xFF26364A))
                Text(status.replace("_", " "), color = color, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, lineHeight = 21.sp)
                if (isLoading) {
                    Spacer(Modifier.height(14.dp))
                    CircularProgressIndicator()
                }
            }
        }

        if (rejected && application.rejectionReason.isNotBlank()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Reason for rejection", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(application.rejectionReason, color = Color(0xFF26364A))
                }
            }
        }

        if (errorMessage != null) {
            Text(errorMessage, color = Color(0xFFB91C1C), fontSize = 13.sp)
        }

    }
    }
}
