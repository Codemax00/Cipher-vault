package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.EncryptedFileRecord
import com.example.domain.ExpiryOption
import com.example.domain.FilePermission
import com.example.domain.InputValidator
import com.example.domain.PermissionEvaluator
import com.example.domain.SharePermissionRecord
import com.example.domain.ShareStatus
import com.example.domain.UiState
import com.example.domain.UserLookupEntry
import com.example.ui.components.CipherBadge
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorStateView
import com.example.ui.components.ShareStatusPill
import com.example.ui.components.formatShortDate
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.VaultAmber
import com.example.ui.theme.VaultEmerald
import com.example.ui.viewmodel.RecipientLookupState
import com.example.ui.viewmodel.ShareActionFeedback

/**
 * Screen 10: Share Encrypted File (Privacy-Preserving Email-Hash Discovery + RSA Key Wrapping)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ShareFileScreen(
    file: EncryptedFileRecord?,
    emailVerified: Boolean,
    lookupState: RecipientLookupState,
    feedback: ShareActionFeedback,
    onLookupEmail: (String) -> Unit,
    onConfirmShare: (
        file: EncryptedFileRecord,
        recipient: UserLookupEntry,
        recipientEmail: String,
        permissions: Set<FilePermission>,
        expiry: ExpiryOption
    ) -> Unit,
    onBack: () -> Unit
) {
    var emailInput by remember { mutableStateOf(lookupState.queryEmail) }
    var selectedPermissions by remember { mutableStateOf(setOf(FilePermission.VIEW)) }
    var selectedExpiry by remember { mutableStateOf(ExpiryOption.SEVEN_DAYS) }
    var showReviewDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Share Encrypted File") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("share_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (file == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                ErrorStateView(message = "File not found.")
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (!emailVerified) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = VaultAmber.copy(alpha = 0.16f)),
                    border = BorderStroke(1.dp, VaultAmber)
                ) {
                    Text(
                        text = "Email verification required: verify your Firebase Authentication email before creating recipient key envelopes.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("Selected Encrypted File", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(file.fileName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${InputValidator.formatByteSize(file.originalSizeBytes)} · ${file.algorithm}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Step 1: Privacy-Preserving User Discovery
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("1. Find Registered Recipient", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Lookup uses an exact SHA-256 email hash so user directories are never exposed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = emailInput,
                            onValueChange = { emailInput = it },
                            label = { Text("Recipient Email Address") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("share_recipient_email_input")
                        )
                        Button(
                            onClick = { onLookupEmail(emailInput) },
                            enabled = !lookupState.searching,
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("share_lookup_button")
                        ) {
                            if (lookupState.searching) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.PersonSearch, contentDescription = "Find recipient")
                            }
                        }
                    }

                    if (lookupState.error != null) {
                        Text(
                            text = lookupState.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    lookupState.foundRecipient?.let { recipient ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = VaultEmerald.copy(alpha = 0.12f)),
                            border = BorderStroke(1.dp, VaultEmerald.copy(alpha = 0.5f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = VaultEmerald, modifier = Modifier.size(18.dp))
                                    Text(recipient.displayName, style = MaterialTheme.typography.titleSmall)
                                    Text("@${recipient.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    text = "Public Key Fingerprint: ${recipient.keyFingerprint}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Step 2: Fine-Grained Permissions
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("2. Assign Permissions", style = MaterialTheme.typography.titleMedium)
                    FilePermission.entries.forEach { perm ->
                        val checked = perm in selectedPermissions
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedPermissions = if (checked) {
                                        (selectedPermissions - perm).ifEmpty { setOf(FilePermission.VIEW) }
                                    } else {
                                        selectedPermissions + perm
                                    }
                                }
                                .padding(vertical = 4.dp)
                                .testTag("permission_toggle_${perm.name}")
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    selectedPermissions = if (isChecked) {
                                        selectedPermissions + perm
                                    } else {
                                        (selectedPermissions - perm).ifEmpty { setOf(FilePermission.VIEW) }
                                    }
                                }
                            )
                            Column {
                                Text(perm.label, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = perm.shortDescription,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Step 3: Expiration Time
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("3. Access Expiration", style = MaterialTheme.typography.titleMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ExpiryOption.entries.forEach { option ->
                            FilterChip(
                                selected = selectedExpiry == option,
                                onClick = { selectedExpiry = option },
                                label = { Text(option.label) },
                                modifier = Modifier.testTag("expiry_chip_${option.name}")
                            )
                        }
                    }
                }
            }

            if (feedback.error != null) {
                ErrorStateView(message = feedback.error)
            }

            Button(
                onClick = { showReviewDialog = true },
                enabled = !feedback.busy && emailVerified && lookupState.foundRecipient != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("share_review_button")
            ) {
                Icon(Icons.Filled.Key, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (feedback.busy) "Wrapping Key Envelope..." else "Review & Share Key Envelope")
            }
        }

        val recipient = lookupState.foundRecipient
        if (showReviewDialog && recipient != null) {
            AlertDialog(
                onDismissRequest = { showReviewDialog = false },
                title = { Text("Confirm Encrypted Share") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("File: ${file.fileName}", fontWeight = FontWeight.SemiBold)
                        Text("Recipient: ${recipient.displayName} (${lookupState.queryEmail})")
                        Text("Key Fingerprint: ${recipient.keyFingerprint}", fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall)
                        Text("Permissions: ${selectedPermissions.joinToString { it.label }}")
                        Text("Expiration: ${selectedExpiry.label}")
                        HorizontalDivider()
                        Text(
                            text = "Your device will unwrap the file's AES-256 key inside Android Keystore and wrap a dedicated RSA-OAEP-SHA256 envelope exclusively for this recipient.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showReviewDialog = false
                            onConfirmShare(
                                file,
                                recipient,
                                lookupState.queryEmail,
                                selectedPermissions,
                                selectedExpiry
                            )
                        },
                        modifier = Modifier.testTag("confirm_share_dialog_button")
                    ) {
                        Text("Confirm & Share")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showReviewDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

/**
 * Screens 11 & 12 Hub: Received Files + Shared Files (plus direct standalone entry points)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharingHubScreen(
    initialTab: Int = 0,
    inboundSharesState: UiState<List<SharePermissionRecord>>,
    outboundSharesState: UiState<List<SharePermissionRecord>>,
    onOpenReceivedFile: (SharePermissionRecord) -> Unit,
    onOpenManageAccess: (String?) -> Unit
) {
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (selectedTab == 0) "Received Files" else "Shared Files") },
                actions = {
                    TextButton(
                        onClick = { onOpenManageAccess(null) },
                        modifier = Modifier.testTag("open_access_manager_button")
                    ) {
                        Text("Permissions")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Received Files") },
                    modifier = Modifier.testTag("tab_received_files")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Shared by Me") },
                    modifier = Modifier.testTag("tab_shared_by_me")
                )
            }

            if (selectedTab == 0) {
                ReceivedFilesList(
                    inboundSharesState = inboundSharesState,
                    onOpenReceivedFile = onOpenReceivedFile
                )
            } else {
                SharedFilesList(
                    outboundSharesState = outboundSharesState,
                    onManageShare = { share -> onOpenManageAccess(share.fileId) }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReceivedFilesList(
    inboundSharesState: UiState<List<SharePermissionRecord>>,
    onOpenReceivedFile: (SharePermissionRecord) -> Unit
) {
    when (inboundSharesState) {
        UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is UiState.Error -> Box(Modifier.padding(16.dp)) {
            ErrorStateView(message = inboundSharesState.message)
        }
        is UiState.Success -> {
            if (inboundSharesState.data.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Filled.Inbox,
                    title = "No Received Files",
                    subtitle = "Files securely shared with your verified email address will appear here."
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(inboundSharesState.data, key = { it.id }) { share ->
                        val effectiveStatus = PermissionEvaluator.effectiveShareStatus(share)
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = effectiveStatus == ShareStatus.ACTIVE) {
                                    onOpenReceivedFile(share)
                                }
                                .testTag("received_share_card_${share.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = share.fileName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    ShareStatusPill(status = effectiveStatus)
                                }
                                Text(
                                    text = "From: ${share.ownerName} (${share.ownerEmail})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Shared: ${formatTimestamp(share.createdAt)} · Expires: ${formatShortDate(share.expiresAt?.toDate())}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    share.parsedPermissions().forEach { perm ->
                                        CipherBadge(text = perm.label.uppercase())
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SharedFilesList(
    outboundSharesState: UiState<List<SharePermissionRecord>>,
    onManageShare: (SharePermissionRecord) -> Unit
) {
    when (outboundSharesState) {
        UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is UiState.Error -> Box(Modifier.padding(16.dp)) {
            ErrorStateView(message = outboundSharesState.message)
        }
        is UiState.Success -> {
            if (outboundSharesState.data.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Filled.Share,
                    title = "No Shared Files Yet",
                    subtitle = "Open any file in My Vault to share an encrypted key envelope with another registered user."
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(outboundSharesState.data, key = { it.id }) { share ->
                        val effectiveStatus = PermissionEvaluator.effectiveShareStatus(share)
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onManageShare(share) }
                                .testTag("outbound_share_card_${share.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = share.fileName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    ShareStatusPill(status = effectiveStatus)
                                }
                                Text(
                                    text = "Recipient: ${share.recipientName} (${share.recipientEmail})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Shared: ${formatTimestamp(share.createdAt)} · Expires: ${formatShortDate(share.expiresAt?.toDate())}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    share.parsedPermissions().forEach { perm ->
                                        CipherBadge(text = perm.label.uppercase())
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Screen 13: Access Permissions Manager (Modify Permissions, Extend Expiry, Instant Revocation)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccessPermissionsScreen(
    filterFileId: String?,
    ownedFiles: List<EncryptedFileRecord>,
    outboundSharesState: UiState<List<SharePermissionRecord>>,
    feedback: ShareActionFeedback,
    onModifyShare: (EncryptedFileRecord, SharePermissionRecord, Set<FilePermission>, ExpiryOption) -> Unit,
    onRevokeShare: (EncryptedFileRecord, SharePermissionRecord) -> Unit,
    onBack: () -> Unit
) {
    var sharePendingRevoke by remember { mutableStateOf<SharePermissionRecord?>(null) }
    var sharePendingEdit by remember { mutableStateOf<SharePermissionRecord?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Access Permissions") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("access_permissions_back_button")) {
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
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Text(
                    text = stringResource(R.string.revocation_limitation_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp)
                )
            }

            if (feedback.error != null) {
                ErrorStateView(message = feedback.error)
            }

            when (outboundSharesState) {
                UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                is UiState.Error -> ErrorStateView(message = outboundSharesState.message)
                is UiState.Success -> {
                    val shares = outboundSharesState.data.filter {
                        filterFileId == null || it.fileId == filterFileId
                    }
                    if (shares.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Filled.Block,
                            title = "No Access Grants",
                            subtitle = "Active and revoked recipient access grants for your encrypted files appear here."
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            items(shares, key = { it.id }) { share ->
                                val status = PermissionEvaluator.effectiveShareStatus(share)
                                val parentFile = ownedFiles.firstOrNull { it.id == share.fileId }
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(share.fileName, style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    text = "${share.recipientName} (${share.recipientEmail})",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            ShareStatusPill(status = status)
                                        }
                                        Text(
                                            text = "Granted: ${formatTimestamp(share.createdAt)} · Expires: ${formatShortDate(share.expiresAt?.toDate())}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            share.parsedPermissions().forEach { perm ->
                                                CipherBadge(text = perm.label.uppercase())
                                            }
                                        }
                                        if (parentFile != null) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                OutlinedButton(
                                                    onClick = { sharePendingEdit = share },
                                                    enabled = !feedback.busy,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("modify_share_button_${share.id}")
                                                ) {
                                                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(if (status == ShareStatus.REVOKED) "Re-Grant" else "Modify")
                                                }
                                                if (status != ShareStatus.REVOKED) {
                                                    Button(
                                                        onClick = { sharePendingRevoke = share },
                                                        enabled = !feedback.busy,
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = MaterialTheme.colorScheme.error,
                                                            contentColor = MaterialTheme.colorScheme.onError
                                                        ),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .testTag("revoke_share_button_${share.id}")
                                                    ) {
                                                        Icon(Icons.Filled.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                        Text("Revoke")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        sharePendingRevoke?.let { share ->
            val parentFile = ownedFiles.firstOrNull { it.id == share.fileId }
            if (parentFile != null) {
                ConfirmActionDialog(
                    title = "Revoke Access Immediately?",
                    message = "Revoking ${share.recipientName}'s access to '${share.fileName}' immediately updates Firestore Security Rules to reject future chunk downloads. Note: this cannot delete plaintext files or screenshots already saved before revocation.",
                    confirmLabel = "Revoke Access",
                    destructive = true,
                    onConfirm = {
                        sharePendingRevoke = null
                        onRevokeShare(parentFile, share)
                    },
                    onDismiss = { sharePendingRevoke = null }
                )
            }
        }

        sharePendingEdit?.let { share ->
            val parentFile = ownedFiles.firstOrNull { it.id == share.fileId }
            if (parentFile != null) {
                var editedPerms by remember(share.id) { mutableStateOf(share.parsedPermissions().ifEmpty { setOf(FilePermission.VIEW) }) }
                var editedExpiry by remember(share.id) { mutableStateOf(ExpiryOption.SEVEN_DAYS) }
                AlertDialog(
                    onDismissRequest = { sharePendingEdit = null },
                    title = { Text("Modify Permissions") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${share.recipientName} · ${share.fileName}", style = MaterialTheme.typography.bodySmall)
                            FilePermission.entries.forEach { perm ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = perm in editedPerms,
                                        onCheckedChange = { checked ->
                                            editedPerms = if (checked) {
                                                editedPerms + perm
                                            } else {
                                                (editedPerms - perm).ifEmpty { setOf(FilePermission.VIEW) }
                                            }
                                        }
                                    )
                                    Text(perm.label, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            Text("New Expiration Window", style = MaterialTheme.typography.labelMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ExpiryOption.entries.forEach { opt ->
                                    FilterChip(
                                        selected = editedExpiry == opt,
                                        onClick = { editedExpiry = opt },
                                        label = { Text(opt.label) }
                                    )
                                }
                            }
                        }
                    },
                    confirmButton = {
                        Button(onClick = {
                            sharePendingEdit = null
                            onModifyShare(parentFile, share, editedPerms, editedExpiry)
                        }) {
                            Text("Update Access")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { sharePendingEdit = null }) {
                            Text("Cancel")
                        }
                    }
                )
            }
        }
    }
}
