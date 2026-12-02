
package com.splitstay.app.booking.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import com.splitstay.app.booking.data.BedInquiryChatMessage
import com.splitstay.app.booking.data.BedInquiryChatRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BedInquiryChatScreen(
    inquiryId: String,
    onBack: () -> Unit
) {
    val repository = remember {
        BedInquiryChatRepository()
    }

    val currentUserId = remember {
        FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
    }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var messages by remember(inquiryId) {
        mutableStateOf<List<BedInquiryChatMessage>>(emptyList())
    }

    var messageText by remember(inquiryId) {
        mutableStateOf("")
    }

    var isLoading by remember(inquiryId) {
        mutableStateOf(true)
    }

    var isSending by remember(inquiryId) {
        mutableStateOf(false)
    }

    var errorMessage by remember(inquiryId) {
        mutableStateOf<String?>(null)
    }

    var retryKey by remember(inquiryId) {
        mutableStateOf(0)
    }

    var sendError by remember(inquiryId) {
        mutableStateOf<String?>(null)
    }

    var studentName by remember(inquiryId) {
        mutableStateOf("Student")
    }

    var ownerName by remember(inquiryId) {
        mutableStateOf("Property Owner")
    }

    var isLoadingNames by remember(inquiryId) {
        mutableStateOf(true)
    }

    var namesError by remember(inquiryId) {
        mutableStateOf<String?>(null)
    }

    // Load the actual saved names of both participants.
    LaunchedEffect(inquiryId, retryKey, repository) {
        isLoadingNames = true
        namesError = null

        try {
            val participants =
                repository.getParticipantNames(inquiryId)

            studentName = participants.studentName
            ownerName = participants.ownerName
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            namesError = error.localizedMessage
                ?: "Unable to load participant names."
        } finally {
            isLoadingNames = false
        }
    }

    // Observe chat messages.
    LaunchedEffect(inquiryId, retryKey, repository) {
        isLoading = true
        errorMessage = null

        try {
            repository.observeMessages(inquiryId)
                .catch { error ->
                    if (error is CancellationException) throw error

                    errorMessage = error.localizedMessage
                        ?: "Unable to load this conversation."

                    isLoading = false
                }
                .collect { latestMessages ->
                    messages = latestMessages
                    isLoading = false
                    errorMessage = null
                }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            errorMessage = error.localizedMessage
                ?: "Unable to connect to this conversation."

            isLoading = false
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val otherParticipantName = remember(
        currentUserId,
        messages,
        studentName,
        ownerName
    ) {
        // The inquiry participant names are used for the header.
        // Message role is not needed to determine the other person.
        if (messages.any { it.senderId == currentUserId &&
                    it.senderRole == "OWNER" }
        ) {
            studentName
        } else if (messages.any { it.senderId == currentUserId &&
                    it.senderRole == "STUDENT" }
        ) {
            ownerName
        } else {
            ownerName
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Inquiry Chat",
                            fontWeight = FontWeight.SemiBold
                        )

                        Text(
                            text = if (isLoadingNames) {
                                "Private conversation"
                            } else {
                                "Chat with $otherParticipantName"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text("Back")
                    }
                }
            )
        }
    ) { paddingValues ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {

            if (namesError != null) {
                Text(
                    text = namesError.orEmpty(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(
                        horizontal = 16.dp,
                        vertical = 4.dp
                    )
                )
            }

            when {

                isLoading && messages.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator()

                        Spacer(modifier = Modifier.height(12.dp))

                        Text("Loading conversation...")
                    }
                }

                errorMessage != null && messages.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = errorMessage ?: "Something went wrong.",
                            color = MaterialTheme.colorScheme.error
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Button(
                            onClick = {
                                retryKey++
                            }
                        ) {
                            Text("Retry")
                        }
                    }
                }

                else -> {

                    if (errorMessage != null) {
                        Text(
                            text = errorMessage ?: "",
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(12.dp)
                        )
                    }

                    if (messages.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "No messages yet",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )

                            Text(
                                text = "Start the conversation about this bed inquiry.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                items = messages,
                                key = { it.id }
                            ) { message ->

                                val senderName =
                                    if (message.senderRole == "OWNER") {
                                        ownerName
                                    } else {
                                        studentName
                                    }

                                ChatMessageBubble(
                                    message = message,
                                    isMine = message.senderId == currentUserId,
                                    senderName = senderName
                                )
                            }
                        }
                    }
                }
            }

            sendError?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(
                        horizontal = 16.dp,
                        vertical = 4.dp
                    )
                )
            }

            Surface(
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {

                    androidx.compose.material3.OutlinedTextField(
                        value = messageText,
                        onValueChange = {
                            if (it.length <= 2000) {
                                messageText = it
                                sendError = null
                            }
                        },
                        modifier = Modifier.weight(1f),
                        placeholder = {
                            Text("Type a message...")
                        },
                        enabled = !isSending,
                        maxLines = 4
                    )

                    Button(
                        enabled = messageText.isNotBlank() && !isSending,
                        onClick = {
                            val textToSend = messageText.trim()

                            if (textToSend.isNotEmpty()) {
                                scope.launch {
                                    isSending = true
                                    sendError = null

                                    try {
                                        repository.sendMessage(
                                            inquiryId = inquiryId,
                                            messageText = textToSend
                                        )

                                        messageText = ""
                                    } catch (error: Exception) {
                                        sendError = error.localizedMessage
                                            ?: "Message could not be sent. Please try again."
                                    } finally {
                                        isSending = false
                                    }
                                }
                            }
                        }
                    ) {
                        if (isSending) {
                            CircularProgressIndicator(
                                modifier = Modifier.height(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text("Send")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: BedInquiryChatMessage,
    isMine: Boolean,
    senderName: String
) {
    val bubbleColor = if (isMine) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }

    val alignment = if (isMine) {
        Alignment.End
    } else {
        Alignment.Start
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Surface(
            color = bubbleColor,
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isMine) 16.dp else 4.dp,
                bottomEnd = if (isMine) 4.dp else 16.dp
            ),
            modifier = Modifier.fillMaxWidth(0.85f)
        ) {
            Column(
                modifier = Modifier.padding(
                    horizontal = 12.dp,
                    vertical = 9.dp
                )
            ) {
                Text(
                    text = senderName.ifBlank {
                        if (message.senderRole == "OWNER") {
                            "Property Owner"
                        } else {
                            "Student"
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 3.dp)
                )

                val timestamp = message.createdAt?.toDate()

                if (timestamp != null) {
                    Text(
                        text = SimpleDateFormat(
                            "dd MMM, hh:mm a",
                            Locale.getDefault()
                        ).format(timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.End)
                            .padding(top = 4.dp)
                    )
                }
            }
        }
    }
}
