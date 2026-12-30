package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.VaultSettingsState
import com.example.domain.AuditLogRecord
import com.example.domain.AuditResultStatus
import com.example.domain.ThemeMode
import com.example.domain.UiState
import com.example.domain.UserProfile
import com.example.ui.components.CipherBadge
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorStateView
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.VaultAmber
import com.example.ui.theme.VaultCrimson
import com.example.ui.theme.VaultEmerald
import com.example.ui.viewmodel.ProfileActionState

/**
 * Screen 14: Activity History & Immutable Security Audit Logs
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ActivityHistoryScreen(
    logsState: UiState<List<AuditLogRecord>>
) {
    var statusFilter by remember { mutableStateOf("ALL") }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Security Activity & Audit Logs") })
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ALL" to "All Events", "SUCCESS" to "Success", "DENIED" to "Denied", "FAILED" to "Failed").forEach { (key, label) ->
                    FilterChip(
                        selected = statusFilter == key,
                        onClick = { statusFilter = key },
                        label = { Text(label) },
                        modifier = Modifier.testTag("audit_filter_$key")
                    )
                }
            }

            when (logsState) {
                UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                is UiState.Error -> ErrorStateView(message = logsState.message)
                is UiState.Success -> {
                    val filtered = logsState.data.filter {
                        statusFilter == "ALL" || it.status == statusFilter
                    }
                    if (filtered.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Filled.History,
                            title = "No Matching Audit Events",
                            subtitle = "All authentication, encryption, sharing, decryption, and revocation events are logged automatically without storing secrets or plaintext."
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            items(filtered, key = { it.id.ifBlank { it.hashCode().toString() } }) { log ->
                                val statusColor = when (log.parsedStatus()) {
                                    AuditResultStatus.SUCCESS -> VaultEmerald
                                    AuditResultStatus.DENIED -> VaultCrimson
                                    AuditResultStatus.FAILED -> VaultAmber
                                }
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                            CipherBadge(
                                                text = log.status,
                                                containerColor = statusColor.copy(alpha = 0.16f),
                                                contentColor = statusColor
                                            )
                                        }
                                        Text(
                                            text = log.summary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = log.actorEmail.ifBlank { log.actorUid.take(10) },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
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
            }
        }
    }
}

/**
 * Screen 15: User Profile
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserProfileScreen(
    profile: UserProfile?,
    actionState: ProfileActionState,
    onUpdateProfile: (UserProfile, String, String) -> Unit,
    onNavigateToEmailVerify: () -> Unit,
    onNavigateToRecovery: () -> Unit,
    onBack: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var copiedNotice by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("User Profile") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("profile_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (profile == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        var fullName by remember(profile.fullName) { mutableStateOf(profile.fullName) }
        var username by remember(profile.username) { mutableStateOf(profile.username) }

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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = profile.fullName.take(2).uppercase(),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Column {
                            Text(profile.fullName, style = MaterialTheme.typography.titleLarge)
                            Text("@${profile.username} · ${profile.email}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CipherBadge(text = "ROLE: ${profile.role}")
                        CipherBadge(
                            text = if (profile.emailVerified) "EMAIL VERIFIED" else "UNVERIFIED",
                            containerColor = (if (profile.emailVerified) VaultEmerald else VaultAmber).copy(alpha = 0.16f),
                            contentColor = if (profile.emailVerified) VaultEmerald else VaultAmber
                        )
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
                        Text("RSA-2048 Public Key Fingerprint", style = MaterialTheme.typography.titleSmall)
                        IconButton(onClick = {
                            clipboard.setText(AnnotatedString(profile.keyFingerprint))
                            copiedNotice = true
                        }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy fingerprint")
                        }
                    }
                    Text(
                        text = profile.keyFingerprint,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = MonoFontFamily,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (copiedNotice) {
                        Text("Fingerprint copied to clipboard.", style = MaterialTheme.typography.bodySmall, color = VaultEmerald)
                    }
                    Text(
                        text = "Registered: ${formatTimestamp(profile.createdAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Edit Profile Identity", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        label = { Text("Full Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("profile_fullname_input")
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("profile_username_input")
                    )
                    Button(
                        onClick = { onUpdateProfile(profile, fullName, username) },
                        enabled = !actionState.busy,
                        modifier = Modifier.fillMaxWidth().testTag("profile_save_button")
                    ) {
                        Text("Save Profile Changes")
                    }
                }
            }

            if (actionState.errorMessage != null) {
                ErrorStateView(message = actionState.errorMessage)
            }
            if (actionState.successMessage != null) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Text(
                        text = actionState.successMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onNavigateToEmailVerify,
                    modifier = Modifier.weight(1f).testTag("profile_email_verify_button")
                ) {
                    Icon(Icons.Filled.MarkEmailRead, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Email Status")
                }
                OutlinedButton(
                    onClick = onNavigateToRecovery,
                    modifier = Modifier.weight(1f).testTag("profile_recovery_button")
                ) {
                    Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Key Recovery")
                }
            }
        }
    }
}

/**
 * Screen 16: Settings (Theme Toggle, Security Preferences, Cache Clearing, Logout)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settingsState: VaultSettingsState,
    onSelectTheme: (ThemeMode) -> Unit,
    onTogglePassphraseGuard: (Boolean) -> Unit,
    onClearDecryptedCache: () -> Unit,
    onNavigateToSecurityInfo: () -> Unit,
    onNavigateToRecovery: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit
) {
    var showLogoutDialog by remember { mutableStateOf(false) }
    var cacheClearedBanner by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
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
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Appearance & Theme", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settingsState.themeMode == mode,
                                onClick = { onSelectTheme(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("theme_chip_${mode.name}")
                            )
                        }
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Session & Vault Hygiene", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Strict Sensitive Action Reminder", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Highlight passphrase verification before key rotation.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settingsState.requirePassphraseOnSensitiveActions,
                            onCheckedChange = onTogglePassphraseGuard
                        )
                    }
                    HorizontalDivider()
                    OutlinedButton(
                        onClick = {
                            onClearDecryptedCache()
                            cacheClearedBanner = true
                        },
                        modifier = Modifier.fillMaxWidth().testTag("settings_clear_cache_button")
                    ) {
                        Icon(Icons.Filled.CleaningServices, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Zeroize In-Memory Decrypted Buffers")
                    }
                    if (cacheClearedBanner) {
                        Text(
                            text = "In-memory decrypted file buffers overwritten and cleared.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultEmerald
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onNavigateToRecovery,
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Filled.Key, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Recovery & Keystore Management")
            }

            OutlinedButton(
                onClick = onNavigateToSecurityInfo,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_security_info_button")
            ) {
                Icon(Icons.Filled.Security, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Security Architecture & Limitations")
            }

            Button(
                onClick = { showLogoutDialog = true },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("settings_logout_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Sign Out & Clear Session")
            }
        }

        if (showLogoutDialog) {
            ConfirmActionDialog(
                title = "Sign Out of CipherVault?",
                message = "Signing out terminates your Firebase session, detaches cloud listeners, and zeroes any decrypted file previews in memory. Your Android Keystore private key remains protected on this device.",
                confirmLabel = "Sign Out",
                destructive = true,
                onConfirm = {
                    showLogoutDialog = false
                    onSignOut()
                },
                onDismiss = { showLogoutDialog = false }
            )
        }
    }
}

/**
 * Screen 17: Security Information & Cryptographic Architecture Documentation
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityInfoScreen(
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Security Architecture") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("security_info_back_button")) {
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SecurityDocCard(
                icon = Icons.Filled.EnhancedEncryption,
                title = "AES-256-GCM Authenticated File Encryption",
                body = "Every uploaded file receives a freshly generated 256-bit random Data Encryption Key (DEK) and a unique 96-bit SecureRandom GCM nonce (never reused). Encryption executes locally on-device with fileId bound as Associated Authenticated Data (AAD) and a 128-bit authentication tag. Any single-bit modification to ciphertext, IV, or metadata fails both SHA-256 verification and GCM tag authentication."
            )
            SecurityDocCard(
                icon = Icons.Filled.Key,
                title = "Envelope Key Wrapping & Android Keystore",
                body = "Each user generates a hardware-backed RSA-2048 OAEP-SHA256 keypair inside AndroidKeyStore. Private keys are non-exportable and never uploaded. Cloud Firestore stores only X.509 public keys and RSA-wrapped AES key envelopes. Sharing unwraps the file DEK locally and re-wraps it exclusively for the authorized recipient's public key."
            )
            SecurityDocCard(
                icon = Icons.Filled.GppGood,
                title = "Zero-Trust Firestore Security Rules & Revocation",
                body = "Encrypted binary chunks (384 KB slices, up to 5 MB per file) live in a parent-gated Firestore subcollection with list queries disabled. Every chunk read validates active ownership or an ACTIVE, non-expired share permission document at the backend. Revoking access atomically blocks all subsequent downloads."
            )
            SecurityDocCard(
                icon = Icons.Filled.VerifiedUser,
                title = "Documented Cryptographic & Platform Limitations",
                body = "• New-Device Key Recovery: ${stringResource(R.string.keystore_limitation_notice)}\n\n" +
                    "• Post-Download Revocation Boundary: ${stringResource(R.string.revocation_limitation_notice)}\n\n" +
                    "• Firebase Console Optional Expansions: This project uses auto-provisioned Firebase Google Sign-In (Jetpack Credential Manager) and chunked Cloud Firestore encrypted storage for immediate end-to-end execution. To add Email/Password Auth or Firebase Storage buckets for >5 MB files, enable those providers directly in the Firebase Console."
            )
        }
    }
}

@Composable
private fun SecurityDocCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String
) {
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
