package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.crypto.AesGcmCryptoEngine
import com.example.domain.AuditLogRecord
import com.example.domain.DashboardStats
import com.example.domain.DecryptedFilePayload
import com.example.domain.EncryptedFileRecord
import com.example.domain.FilePermission
import com.example.domain.InputValidator
import com.example.domain.PermissionEvaluator
import com.example.domain.SharePermissionRecord
import com.example.domain.TransferProgress
import com.example.domain.UiState
import com.example.domain.UserProfile
import com.example.ui.components.CipherBadge
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorStateView
import com.example.ui.components.MetricCard
import com.example.ui.components.TransferProgressCard
import com.example.ui.components.fileIconForMime
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.VaultAmber
import com.example.ui.theme.VaultCipherCyan
import com.example.ui.theme.VaultEmerald
import com.example.ui.viewmodel.VaultOperationFeedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Screen 6: Home Dashboard (Real Firestore Metrics + Recent Activity)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardScreen(
    profile: UserProfile,
    stats: DashboardStats,
    recentLogs: List<AuditLogRecord>,
    hasLocalKey: Boolean,
    onNavigateToUpload: () -> Unit,
    onNavigateToMyFiles: () -> Unit,
    onNavigateToSharedFiles: () -> Unit,
    onNavigateToReceivedFiles: () -> Unit,
    onNavigateToActivity: () -> Unit,
    onNavigateToProfile: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToSecurityInfo: () -> Unit,
    onNavigateToEmailVerify: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("CipherVault", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Welcome, ${profile.fullName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onNavigateToSecurityInfo,
                        modifier = Modifier.testTag("dashboard_security_info_button")
                    ) {
                        Icon(Icons.Filled.Security, contentDescription = "Security Information")
                    }
                    IconButton(
                        onClick = onNavigateToProfile,
                        modifier = Modifier.testTag("dashboard_profile_button")
                    ) {
                        Icon(Icons.Filled.Person, contentDescription = "User Profile")
                    }
                    IconButton(
                        onClick = onNavigateToSettings,
                        modifier = Modifier.testTag("dashboard_settings_button")
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shield,
                                    contentDescription = null,
                                    tint = if (hasLocalKey) VaultEmerald else VaultAmber
                                )
                                Text(
                                    text = if (hasLocalKey) "Vault Keystore Armed" else "Device Key Sync Needed",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            CipherBadge(text = "AES-256-GCM")
                        }
                        Text(
                            text = "RSA-2048 Fingerprint: ${profile.keyFingerprint}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!profile.emailVerified) {
                            OutlinedButton(
                                onClick = onNavigateToEmailVerify,
                                modifier = Modifier.testTag("dashboard_verify_email_banner_button")
                            ) {
                                Text("Verify Email to Unlock Sharing")
                            }
                        }
                        Button(
                            onClick = onNavigateToUpload,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("dashboard_upload_cta")
                        ) {
                            Icon(Icons.Filled.UploadFile, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Encrypt & Upload New File")
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MetricCard(
                            label = "Total Files",
                            value = stats.totalFiles.toString(),
                            icon = Icons.Filled.FolderOpen,
                            accentColor = MaterialTheme.colorScheme.primary,
                            onClick = onNavigateToMyFiles,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("metric_total_files")
                        )
                        MetricCard(
                            label = "Encrypted Files",
                            value = stats.encryptedFiles.toString(),
                            icon = Icons.Filled.EnhancedEncryption,
                            accentColor = VaultEmerald,
                            onClick = onNavigateToMyFiles,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("metric_encrypted_files")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MetricCard(
                            label = "Shared by Me",
                            value = stats.sharedByUser.toString(),
                            icon = Icons.Filled.Share,
                            accentColor = VaultCipherCyan,
                            onClick = onNavigateToSharedFiles,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("metric_shared_files")
                        )
                        MetricCard(
                            label = "Received Files",
                            value = stats.receivedFiles.toString(),
                            icon = Icons.Filled.Inbox,
                            accentColor = VaultAmber,
                            onClick = onNavigateToReceivedFiles,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("metric_received_files")
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Recent Security Activity", style = MaterialTheme.typography.titleMedium)
                    TextButton(
                        onClick = onNavigateToActivity,
                        modifier = Modifier.testTag("dashboard_view_all_activity")
                    ) {
                        Text("View All")
                    }
                }
            }

            if (recentLogs.isEmpty()) {
                item {
                    EmptyStateView(
                        icon = Icons.Filled.History,
                        title = "No Activity Yet",
                        subtitle = "Encrypt and upload your first file to start recording tamper-evident audit logs."
                    )
                }
            } else {
                items(recentLogs.take(5), key = { it.id.ifBlank { it.hashCode().toString() } }) { log ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = log.parsedEventType().label,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                CipherBadge(text = log.status)
                            }
                            Text(
                                text = log.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatTimestamp(log.createdAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Screen 7: My Files (Owner's Encrypted Files)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MyFilesScreen(
    filesState: UiState<List<EncryptedFileRecord>>,
    onOpenFile: (EncryptedFileRecord) -> Unit,
    onUploadFile: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("ALL") }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("My Encrypted Files") })
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onUploadFile,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("my_files_upload_fab")
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Encrypt and upload file")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("Search encrypted files...") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("my_files_search_input")
            )

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ALL" to "All", "PDF" to "PDF", "IMG" to "Images", "DOC" to "Docs & Text", "SHARED" to "Shared").forEach { (key, label) ->
                    FilterChip(
                        selected = selectedFilter == key,
                        onClick = { selectedFilter = key },
                        label = { Text(label) }
                    )
                }
            }

            when (filesState) {
                UiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    ErrorStateView(message = filesState.message)
                }
                is UiState.Success -> {
                    val filtered = filesState.data.filter { file ->
                        val matchesQuery = searchQuery.isBlank() ||
                            file.fileName.contains(searchQuery, ignoreCase = true) ||
                            file.description.contains(searchQuery, ignoreCase = true)
                        val matchesFilter = when (selectedFilter) {
                            "PDF" -> file.mimeType.contains("pdf", ignoreCase = true)
                            "IMG" -> file.mimeType.startsWith("image/", ignoreCase = true)
                            "DOC" -> file.mimeType.startsWith("text/", ignoreCase = true) || file.mimeType.contains("word", ignoreCase = true)
                            "SHARED" -> file.activeRecipientUids.isNotEmpty()
                            else -> true
                        }
                        matchesQuery && matchesFilter
                    }

                    if (filtered.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Filled.EnhancedEncryption,
                            title = if (filesState.data.isEmpty()) "Your Vault Is Empty" else "No Matching Files",
                            subtitle = if (filesState.data.isEmpty()) {
                                "Select a document or image to encrypt locally with AES-256-GCM before uploading."
                            } else {
                                "Try clearing your search or switching filters."
                            },
                            actionLabel = if (filesState.data.isEmpty()) "Encrypt & Upload" else null,
                            onAction = if (filesState.data.isEmpty()) onUploadFile else null
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 84.dp)
                        ) {
                            items(filtered, key = { it.id }) { file ->
                                EncryptedFileCard(
                                    file = file,
                                    onClick = { onOpenFile(file) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EncryptedFileCard(
    file: EncryptedFileRecord,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("encrypted_file_card_${file.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = fileIconForMime(file.mimeType),
                    contentDescription = file.mimeType,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = file.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${InputValidator.formatByteSize(file.originalSizeBytes)} · ${file.chunkCount} chunk(s) · ${formatTimestamp(file.createdAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CipherBadge(text = "AES-256-GCM")
                    if (file.activeRecipientUids.isNotEmpty()) {
                        CipherBadge(
                            text = "${file.activeRecipientUids.size} SHARED",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }
    }
}

private data class SelectedLocalFile(
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val bytes: ByteArray? = null,
    val readError: String? = null
)

/**
 * Screen 8: Upload & Client-Side Encrypt File (Android SAF Zero-Permission Picker)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UploadFileScreen(
    profile: UserProfile,
    transferProgress: TransferProgress,
    feedback: VaultOperationFeedback,
    onEncryptAndUpload: (
        fileName: String,
        mimeType: String,
        description: String,
        bytes: ByteArray
    ) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedFile by remember { mutableStateOf<SelectedLocalFile?>(null) }
    var description by remember { mutableStateOf("") }
    var readingFile by remember { mutableStateOf(false) }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        readingFile = true
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                try {
                    val cr = context.contentResolver
                    var displayName = "document.bin"
                    var reportedSize = -1L
                    cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) reportedSize = cursor.getLong(sizeIdx)
                        }
                    }
                    val mime = cr.getType(uri) ?: "application/octet-stream"
                    if (reportedSize > AesGcmCryptoEngine.MAX_FILE_SIZE_BYTES) {
                        SelectedLocalFile(
                            uri = uri,
                            name = displayName,
                            mimeType = mime,
                            sizeBytes = reportedSize,
                            readError = "Selected file is ${InputValidator.formatByteSize(reportedSize)} and exceeds the 5 MB limit."
                        )
                    } else {
                        val rawBytes = cr.openInputStream(uri)?.use { stream ->
                            val maxAllowed = AesGcmCryptoEngine.MAX_FILE_SIZE_BYTES.toInt() + 1
                            val buffer = ByteArray(8192)
                            val out = java.io.ByteArrayOutputStream()
                            var total = 0
                            while (true) {
                                val read = stream.read(buffer)
                                if (read <= 0) break
                                total += read
                                if (total > maxAllowed) {
                                    return@use null
                                }
                                out.write(buffer, 0, read)
                            }
                            out.toByteArray()
                        }
                        if (rawBytes == null) {
                            SelectedLocalFile(
                                uri = uri,
                                name = displayName,
                                mimeType = mime,
                                sizeBytes = AesGcmCryptoEngine.MAX_FILE_SIZE_BYTES + 1,
                                readError = "File exceeds the 5 MB encrypted upload limit."
                            )
                        } else if (rawBytes.isEmpty()) {
                            SelectedLocalFile(
                                uri = uri,
                                name = displayName,
                                mimeType = mime,
                                sizeBytes = 0L,
                                readError = "Selected file is empty and cannot be encrypted."
                            )
                        } else {
                            SelectedLocalFile(
                                uri = uri,
                                name = displayName,
                                mimeType = mime,
                                sizeBytes = rawBytes.size.toLong(),
                                bytes = rawBytes
                            )
                        }
                    }
                } catch (e: Exception) {
                    SelectedLocalFile(
                        uri = uri,
                        name = "Unreadable file",
                        mimeType = "application/octet-stream",
                        sizeBytes = 0L,
                        readError = e.localizedMessage ?: "Failed to read selected file from storage."
                    )
                }
            }
            selectedFile = loaded
            readingFile = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Encrypt & Upload File") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("upload_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Client-Side Encryption Pipeline", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Files (PDF, TXT, DOC/DOCX, JPG/PNG, or any Android document up to 5 MB) are encrypted on-device using a unique 256-bit AES-GCM key and 96-bit random nonce. Only encrypted 384 KB chunks and your RSA-wrapped key envelope are uploaded.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = { documentPickerLauncher.launch(arrayOf("*/*")) },
                        enabled = !feedback.busy && !readingFile,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("select_file_picker_button")
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (selectedFile == null) "Select File From Device" else "Choose Different File")
                    }
                }
            }

            if (readingFile) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text("Reading selected document...", style = MaterialTheme.typography.bodyMedium)
                }
            }

            selectedFile?.let { file ->
                if (file.readError != null) {
                    ErrorStateView(message = file.readError)
                } else {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = fileIconForMime(file.mimeType),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${InputValidator.formatByteSize(file.sizeBytes)} · ${file.mimeType}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            CipherBadge(text = "READY")
                        }
                    }

                    OutlinedTextField(
                        value = description,
                        onValueChange = { if (it.length <= 500) description = it },
                        label = { Text("Description / Notes (Optional)") },
                        minLines = 2,
                        maxLines = 4,
                        supportingText = { Text("${description.length}/500 characters") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("upload_description_input")
                    )

                    TransferProgressCard(progress = transferProgress)

                    Button(
                        onClick = {
                            file.bytes?.let { raw ->
                                onEncryptAndUpload(file.name, file.mimeType, description, raw)
                            }
                        },
                        enabled = !feedback.busy && file.bytes != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("confirm_encrypt_upload_button")
                    ) {
                        Icon(Icons.Filled.CloudUpload, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (feedback.busy) "Encrypting & Uploading..." else "Encrypt with AES-256-GCM & Upload")
                    }
                }
            }

            if (feedback.error != null) {
                ErrorStateView(message = feedback.error)
            }
        }
    }
}

/**
 * Screen 9: File Details (Cryptographic Metadata, Decrypt & Preview, Export, Metadata Edit, Share, Delete)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FileDetailsScreen(
    currentUserId: String,
    file: EncryptedFileRecord?,
    shareRecord: SharePermissionRecord?,
    decryptedPayload: DecryptedFilePayload?,
    transferProgress: TransferProgress,
    feedback: VaultOperationFeedback,
    onDecryptView: (EncryptedFileRecord, SharePermissionRecord?) -> Unit,
    onDecryptExport: (EncryptedFileRecord, SharePermissionRecord?, (DecryptedFilePayload) -> Unit) -> Unit,
    onUpdateMetadata: (EncryptedFileRecord, SharePermissionRecord?, String, String) -> Unit,
    onShareFile: (EncryptedFileRecord) -> Unit,
    onManageAccess: (EncryptedFileRecord) -> Unit,
    onDeleteFile: (EncryptedFileRecord) -> Unit,
    onClearDecrypted: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showDeleteDialog by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var pendingExportBytes by remember { mutableStateOf<ByteArray?>(null) }
    var exportStatus by remember { mutableStateOf<String?>(null) }

    val exportDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(file?.mimeType ?: "*/*")
    ) { uri ->
        val bytesToWrite = pendingExportBytes
        pendingExportBytes = null
        if (uri == null || bytesToWrite == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(bytesToWrite)
                        out.flush()
                    } ?: error("Unable to open output stream for export.")
                }
            }
            exportStatus = result.fold(
                onSuccess = { "Decrypted file exported securely to chosen location." },
                onFailure = { "Export failed: ${it.localizedMessage}" }
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Encrypted File Details") },
                navigationIcon = {
                    IconButton(onClick = {
                        onClearDecrypted()
                        onBack()
                    }, modifier = Modifier.testTag("file_details_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (file == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                ErrorStateView(message = "Encrypted file record not found or access has been revoked.")
            }
            return@Scaffold
        }

        val isOwner = file.ownerId == currentUserId
        val viewEval = PermissionEvaluator.evaluateAccess(currentUserId, file, shareRecord, FilePermission.VIEW)
        val downloadEval = PermissionEvaluator.evaluateAccess(currentUserId, file, shareRecord, FilePermission.DOWNLOAD)
        val editEval = PermissionEvaluator.evaluateAccess(currentUserId, file, shareRecord, FilePermission.EDIT_METADATA)
        val reshareEval = PermissionEvaluator.evaluateAccess(currentUserId, file, shareRecord, FilePermission.RESHARE)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = fileIconForMime(file.mimeType),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(file.fileName, style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = "Owner: ${file.ownerName} (${file.ownerEmail})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (file.description.isNotBlank()) {
                        Text(file.description, style = MaterialTheme.typography.bodyMedium)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CipherBadge(text = file.algorithm)
                        CipherBadge(text = if (isOwner) "ROLE: FILE OWNER" else "ROLE: RECIPIENT")
                        CipherBadge(text = "${InputValidator.formatByteSize(file.originalSizeBytes)} · ${file.chunkCount} CHUNKS")
                    }
                }
            }

            // Cryptographic Integrity Telemetry
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Cryptographic Metadata", style = MaterialTheme.typography.titleSmall)
                    MetadataLine("Ciphertext Size", InputValidator.formatByteSize(file.encryptedSizeBytes))
                    MetadataLine("96-bit GCM IV", file.ivBase64)
                    MetadataLine("SHA-256 Digest", "${file.ciphertextSha256.take(24)}...")
                    MetadataLine("Uploaded", formatTimestamp(file.createdAt))
                    MetadataLine("Active Recipients", file.activeRecipientUids.size.toString())
                }
            }

            TransferProgressCard(progress = transferProgress)

            if (feedback.error != null) {
                ErrorStateView(message = feedback.error)
            }
            if (exportStatus != null) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Text(
                        text = exportStatus!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Primary Decrypt & Access Actions
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { onDecryptView(file, shareRecord) },
                    enabled = !feedback.busy && viewEval.allowed,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("file_decrypt_view_button")
                ) {
                    Icon(Icons.Filled.LockOpen, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Decrypt & Verify In-App")
                }

                if (downloadEval.allowed) {
                    OutlinedButton(
                        onClick = {
                            onDecryptExport(file, shareRecord) { payload ->
                                pendingExportBytes = payload.bytes
                                exportDocumentLauncher.launch(payload.fileName)
                            }
                        },
                        enabled = !feedback.busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("file_decrypt_export_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Decrypt & Export to Device Storage")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isOwner || reshareEval.allowed) {
                        OutlinedButton(
                            onClick = { onShareFile(file) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("file_share_button")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isOwner) "Share" else "Re-Share")
                        }
                    }
                    if (editEval.allowed) {
                        OutlinedButton(
                            onClick = { showEditDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("file_edit_metadata_button")
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Edit Info")
                        }
                    }
                }

                if (isOwner) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onManageAccess(file) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("file_manage_access_button")
                        ) {
                            Icon(Icons.Filled.ManageAccounts, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Permissions")
                        }
                        OutlinedButton(
                            onClick = { showDeleteDialog = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("file_delete_button")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Delete")
                        }
                    }
                }
            }

            // Decrypted Preview Card (Strictly In-Memory)
            if (decryptedPayload != null && decryptedPayload.fileId == file.id) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, VaultEmerald.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = VaultEmerald)
                                Text("Decrypted Preview (In-Memory)", style = MaterialTheme.typography.titleSmall)
                            }
                            TextButton(onClick = onClearDecrypted) {
                                Text("Clear")
                            }
                        }
                        HorizontalDivider()
                        when {
                            decryptedPayload.mimeType.startsWith("image/", ignoreCase = true) -> {
                                val bitmap = remember(decryptedPayload.bytes) {
                                    BitmapFactory.decodeByteArray(
                                        decryptedPayload.bytes,
                                        0,
                                        decryptedPayload.bytes.size
                                    )?.asImageBitmap()
                                }
                                if (bitmap != null) {
                                    Image(
                                        bitmap = bitmap,
                                        contentDescription = "Decrypted image preview",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(240.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                } else {
                                    Text("Image decrypted (${decryptedPayload.bytes.size} bytes), but preview format could not be decoded.")
                                }
                            }
                            decryptedPayload.mimeType.startsWith("text/", ignoreCase = true) ||
                                decryptedPayload.mimeType.contains("json", ignoreCase = true) -> {
                                val textPreview = remember(decryptedPayload.bytes) {
                                    decryptedPayload.bytes.decodeToString().take(4000)
                                }
                                Text(
                                    text = textPreview,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = MonoFontFamily
                                )
                            }
                            else -> {
                                Text(
                                    text = "Decrypted ${InputValidator.formatByteSize(decryptedPayload.bytes.size.toLong())} (${decryptedPayload.mimeType}) with verified AES-256-GCM tag and SHA-256 checksum. Use 'Decrypt & Export' if permitted to open with an external viewer.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showDeleteDialog) {
            ConfirmActionDialog(
                title = "Delete Encrypted File?",
                message = "This permanently removes '${file.fileName}' and all ${file.chunkCount} encrypted cloud chunk(s). Shared recipients will no longer be able to download it.",
                confirmLabel = "Delete Permanently",
                destructive = true,
                onConfirm = {
                    showDeleteDialog = false
                    onDeleteFile(file)
                },
                onDismiss = { showDeleteDialog = false }
            )
        }

        if (showEditDialog) {
            var editedName by remember(file.fileName) { mutableStateOf(file.fileName) }
            var editedDesc by remember(file.description) { mutableStateOf(file.description) }
            AlertDialog(
                onDismissRequest = { showEditDialog = false },
                title = { Text("Edit File Metadata") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = editedName,
                            onValueChange = { editedName = it },
                            label = { Text("File Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = editedDesc,
                            onValueChange = { editedDesc = it },
                            label = { Text("Description") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        showEditDialog = false
                        onUpdateMetadata(file, shareRecord, editedName, editedDesc)
                    }) {
                        Text("Save")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showEditDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
private fun MetadataLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = MonoFontFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
