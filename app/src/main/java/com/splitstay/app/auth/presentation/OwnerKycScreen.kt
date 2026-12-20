
package com.splitstay.app.auth.presentation

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splitstay.app.kyc.data.KycApplication
import com.splitstay.app.kyc.presentation.KycViewModel
import kotlinx.coroutines.launch

@Composable
fun OwnerKycScreen(
    kycViewModel: KycViewModel
) {
    val savedApplication by kycViewModel.application.collectAsState()
    val isSubmitting by kycViewModel.isSubmitting.collectAsState()
    val submissionError by kycViewModel.errorMessage.collectAsState()

    var ownerName by remember { mutableStateOf(savedApplication.ownerName) }
    var propertyName by remember { mutableStateOf(savedApplication.propertyName) }
    var propertyType by remember { mutableStateOf(savedApplication.propertyType) }
    var propertyAddress by remember { mutableStateOf(savedApplication.propertyAddress) }
    var city by remember { mutableStateOf(savedApplication.city) }
    var pincode by remember { mutableStateOf(savedApplication.pincode) }
    var identityType by remember { mutableStateOf(savedApplication.identityType) }

    var identityDocument by remember { mutableStateOf<Uri?>(null) }
    var hasIdentityDocument by remember {
        mutableStateOf(savedApplication.documentSelected)
    }
    var propertyPhotos by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var savedPhotoCount by remember {
        mutableIntStateOf(savedApplication.propertyPhotoCount)
    }

    var showError by remember { mutableStateOf(false) }
    var showConfirmation by remember { mutableStateOf(false) }

    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            identityDocument = uri
            hasIdentityDocument = true
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            propertyPhotos = uris
            savedPhotoCount = uris.size
        }
    }

    val photoCount = if (propertyPhotos.isNotEmpty()) {
        propertyPhotos.size
    } else {
        savedPhotoCount
    }

    val isFormValid =
        ownerName.isNotBlank() &&
                propertyName.isNotBlank() &&
                propertyAddress.isNotBlank() &&
                city.isNotBlank() &&
                pincode.length == 6 &&
                hasIdentityDocument &&
                photoCount > 0

    // Automatically save non-sensitive form details as a local draft.
    // Identity number characters and actual file contents are not saved.
    LaunchedEffect(
        ownerName,
        propertyName,
        propertyType,
        propertyAddress,
        city,
        pincode,
        identityType,
        hasIdentityDocument,
        photoCount
    ) {
        kycViewModel.saveDraft(
            KycApplication(
                ownerName = ownerName,
                propertyName = propertyName,
                propertyType = propertyType,
                propertyAddress = propertyAddress,
                city = city,
                pincode = pincode,
                identityType = identityType,
                documentSelected = hasIdentityDocument,
                propertyPhotoCount = photoCount,
                status = "DRAFT"
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.VerifiedUser,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )

            Column {
                Text(
                    text = "Owner Verification",
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Complete your verification details",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        Surface(
            color = Color(0xFFEAF4FF),
            shape = RoundedCornerShape(14.dp)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Outlined.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Your draft is saved on this device. Submission sends application details to Firebase for admin review. Selected files remain on this device and are not uploaded.",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        KycSectionTitle("Personal Information", "Your basic details")

        KycField("Owner Full Name", ownerName) {
            ownerName = it
        }

        Spacer(Modifier.height(12.dp))

        KycSectionTitle("Property Information", "Tell us about your property")

        KycField("PG / Hostel Name", propertyName) {
            propertyName = it
        }

        Spacer(Modifier.height(12.dp))

        Text(
            "Property Type",
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp
        )

        Spacer(Modifier.height(6.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("PG", "Hostel").forEach { type ->
                FilterChip(
                    selected = propertyType == type,
                    onClick = { propertyType = type },
                    label = { Text(type) }
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        KycField("Complete Property Address", propertyAddress) {
            propertyAddress = it
        }

        Spacer(Modifier.height(12.dp))

        KycField("City", city) {
            city = it
        }

        Spacer(Modifier.height(12.dp))

        KycField(
            label = "6-digit PIN Code",
            value = pincode,
            onValueChange = {
                pincode = it.filter(Char::isDigit).take(6)
            }
        )

        Spacer(Modifier.height(24.dp))

        KycSectionTitle("Identity Verification", "Confirm your identity")

        Text(
            "Identity Document Type",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )

        Spacer(Modifier.height(6.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("PAN Card", "Aadhaar").forEach { type ->
                FilterChip(
                    selected = identityType == type,
                    onClick = { identityType = type },
                    label = { Text(type) }
                )
            }
        }

        Spacer(Modifier.height(12.dp))


        Spacer(Modifier.height(14.dp))

        UploadCard(
            title = "Identity Document",
            description = "Choose a PDF or image from your device",
            selectedText = if (hasIdentityDocument) {
                "Document selected"
            } else {
                "No document selected"
            },
            icon = Icons.Outlined.Description,
            onClick = {
                documentPicker.launch(
                    arrayOf("application/pdf", "image/*")
                )
            }
        )

        Spacer(Modifier.height(24.dp))

        KycSectionTitle("Property Photos", "Show your accommodation")

        UploadCard(
            title = "Property Images",
            description = "Select room, bathroom and common-area photos",
            selectedText = if (photoCount > 0) {
                "$photoCount photo(s) selected"
            } else {
                "No photos selected"
            },
            icon = Icons.Outlined.AddPhotoAlternate,
            onClick = {
                photoPicker.launch(arrayOf("image/*"))
            }
        )

        Spacer(Modifier.height(14.dp))

        Surface(
            color = Color(0xFFEDE9FE),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                text = "Privacy notice: application details are sent to Firebase. The selected identity document and property photos are not uploaded or visible to reviewers. Arrange document review separately before submitting.",
                modifier = Modifier.padding(14.dp),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        if (submissionError != null) {
            Spacer(Modifier.height(12.dp))
            Text(submissionError.orEmpty(), color = Color(0xFFDC2626), fontSize = 13.sp)
        }

        if (showError) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Please complete all required fields and select your identity document and at least one property photo.",
                color = Color(0xFFDC2626),
                fontSize = 13.sp
            )
        }

        Spacer(Modifier.height(24.dp))

        Button(
            onClick = {
                if (isFormValid) {
                    showError = false
                    showConfirmation = true
                } else {
                    showError = true
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Icon(Icons.Outlined.Send, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(
                "Review KYC Details",
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(Modifier.height(20.dp))
    }

    if (showConfirmation) {
        AlertDialog(
            onDismissRequest = { showConfirmation = false },
            icon = {
                Icon(
                    Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("Details Ready") },
            text = {
                Text(
                    "Submit your application details to Firebase. An authorized administrator can review the application metadata. Your selected document and photos are not uploaded."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !isSubmitting,
                    onClick = {
                        showConfirmation = false

                        kycViewModel.submitForReview(
                            KycApplication(
                                ownerName = ownerName,
                                propertyName = propertyName,
                                propertyType = propertyType,
                                propertyAddress = propertyAddress,
                                city = city,
                                pincode = pincode,
                                identityType = identityType,
                                documentSelected = hasIdentityDocument,
                                propertyPhotoCount = photoCount
                            )
                        )
                    }
                ) {
                    Text(if (isSubmitting) "Submitting..." else "Submit Application")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirmation = false }
                ) {
                    Text("Edit Details")
                }
            }
        )
    }
}

@Composable
private fun KycSectionTitle(
    title: String,
    subtitle: String
) {
    Column {
        Text(
            title,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            subtitle,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Spacer(Modifier.height(14.dp))
}

@Composable
private fun KycField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            focusedLabelColor = MaterialTheme.colorScheme.primary
        )
    )
}

@Composable
private fun UploadCard(
    title: String,
    description: String,
    selectedText: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outline
        ),
        colors = CardDefaults.outlinedCardColors(
            containerColor = Color.White
        )
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp)
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    description,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
                Text(
                    selectedText,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Icon(
                Icons.Outlined.UploadFile,
                contentDescription = "Choose file",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}
