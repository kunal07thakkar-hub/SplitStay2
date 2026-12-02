
package com.splitstay.app.booking.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splitstay.app.booking.data.BedInquiry

private val InquiryBlue = Color(0xFF2878B8)
private val InquiryBackground = Color(0xFFF8FAFC)
private val InquiryText = Color(0xFF334155)
private val InquirySecondary = Color(0xFF64748B)

@Composable
fun StudentBedInquiriesScreen(
    viewModel: BookingViewModel,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.observeStudentBedInquiries()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(InquiryBackground)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back"
                )
            }

            Text(
                text = "My Bed Inquiries",
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = InquiryText,
                modifier = Modifier.weight(1f)
            )

            IconButton(
                onClick = { viewModel.refreshStudentBedInquiries() }
            ) {
                Icon(
                    Icons.Default.Refresh,
                    contentDescription = "Refresh inquiries",
                    tint = InquiryBlue
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "Track the inquiries you have sent for currently occupied beds.",
            color = InquirySecondary,
            fontSize = 13.sp
        )

        Spacer(modifier = Modifier.height(12.dp))

        PullToRefreshBox(
            isRefreshing = state.isLoadingStudentInquiries,
            onRefresh = { viewModel.refreshStudentBedInquiries() },
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (state.studentInquiryError != null) {
                    item {
                        Text(
                            text = state.studentInquiryError.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }

                if (state.isLoadingStudentInquiries &&
                    state.studentBedInquiries.isEmpty()
                ) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator(color = InquiryBlue)
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                "Loading your inquiries...",
                                color = InquirySecondary
                            )
                        }
                    }
                } else if (state.studentBedInquiries.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "No inquiries yet",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = InquiryText
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = "When you enquire about an occupied bed, it will appear here.",
                                color = InquirySecondary,
                                fontSize = 13.sp
                            )

                            if (state.studentInquiryError != null) {
                                Spacer(modifier = Modifier.height(12.dp))

                                Button(
                                    onClick = {
                                        viewModel.refreshStudentBedInquiries()
                                    }
                                ) {
                                    Text("Try again")
                                }
                            }
                        }
                    }
                } else {
                    items(
                        items = state.studentBedInquiries,
                        key = { it.id }
                    ) { inquiry ->
                        StudentInquiryCard(
                            inquiry = inquiry,
                            onOpenChat = { onOpenChat(inquiry.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StudentInquiryCard(
    inquiry: BedInquiry,
    onOpenChat: () -> Unit
) {
    val statusColor = when (inquiry.status.uppercase()) {
        "RESPONDED" -> Color(0xFF15803D)
        "CLOSED" -> Color(0xFF64748B)
        "VIEWED" -> Color(0xFFB45309)
        else -> InquiryBlue
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = inquiry.propertyName.ifBlank { "Property" },
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = InquiryText,
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = inquiry.status.replace("_", " "),
                    color = statusColor,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Room ${inquiry.roomNumber} • Bed ${inquiry.bedNumber}",
                color = InquirySecondary,
                fontSize = 13.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            InquiryDetail(
                label = "Requested move-in",
                value = inquiry.requestedMoveInDate
            )

            InquiryDetail(
                label = "Expected availability",
                value = inquiry.expectedAvailableDate.ifBlank {
                    "Not confirmed"
                }
            )

            if (inquiry.message.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Your message",
                    color = InquiryText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )

                Text(
                    text = inquiry.message,
                    color = InquirySecondary,
                    fontSize = 13.sp
                )
            }

            if (inquiry.ownerReply.isNotBlank()) {
                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Owner's response",
                    color = InquiryText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = inquiry.ownerReply,
                    color = InquirySecondary,
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onOpenChat,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = InquiryBlue
                )
            ) {
                Icon(
                    imageVector = Icons.Default.ChatBubbleOutline,
                    contentDescription = null
                )

                Spacer(modifier = Modifier.padding(horizontal = 4.dp))

                Text("Open Private Chat")
            }
        }
    }
}

@Composable
private fun InquiryDetail(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            color = InquirySecondary,
            fontSize = 12.sp
        )

        Text(
            value,
            color = InquiryText,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp
        )
    }
}
