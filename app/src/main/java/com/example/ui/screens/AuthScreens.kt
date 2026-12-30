package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.crypto.PassphraseCrypto
import com.example.data.AuthCredentialHelper
import com.example.domain.UserProfile
import com.example.ui.components.CipherBadge
import com.example.ui.components.ErrorStateView
import com.example.ui.components.PasswordStrengthMeter
import com.example.ui.theme.VaultAmber
import com.example.ui.theme.VaultEmerald
import com.example.ui.viewmodel.ProfileActionState

/**
 * Screen 1: Splash & Authentication State Loading
 */
@Composable
fun SplashAuthScreen(
    statusText: String = "Verifying cryptographic session...",
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surface
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(32.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_ciphervault_foreground_1795249457475),
                contentDescription = "CipherVault cryptographic emblem",
                modifier = Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(24.dp))
            )
            Text(
                text = "CipherVault",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            CipherBadge(text = "AES-256-GCM · RSA-2048 OAEP")
            Spacer(Modifier.height(8.dp))
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Screen 2: Login Screen (Jetpack Credential Manager Google Sign-In)
 */
@Composable
fun LoginScreen(
    onAuthSuccess: () -> Unit,
    onOpenSecurityOverview: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Attempt silent authorized auto-sign-in once on launch
    LaunchedEffect(Unit) {
        AuthCredentialHelper.attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = {},
            scope = scope
        )
    }

    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(MaterialTheme.shapes.large)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_vault_hero_1795249458371),
                        contentDescription = "CipherVault encrypted network artwork",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color(0xCC090E1A))
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(18.dp)
                    ) {
                        CipherBadge(text = "ZERO-TRUST MOBILE VAULT")
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "CipherVault",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White
                        )
                        Text(
                            text = "Privacy-Preserving Mobile Data Sharing",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFCBD5E1)
                        )
                    }
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Cryptographic Architecture",
                            style = MaterialTheme.typography.titleMedium
                        )
                        SecurityBulletRow(
                            Icons.Filled.EnhancedEncryption,
                            "Client-side AES-256-GCM encryption with unique 96-bit nonces before upload"
                        )
                        SecurityBulletRow(
                            Icons.Filled.Key,
                            "Hardware-backed Android Keystore RSA-2048 OAEP key envelopes for sharing"
                        )
                        SecurityBulletRow(
                            Icons.Filled.VerifiedUser,
                            "Real-time Firestore Security Rules enforcing permissions, expiry & revocation"
                        )
                    }
                }

                if (errorMessage != null) {
                    ErrorStateView(message = errorMessage!!)
                }

                Button(
                    onClick = {
                        isLoading = true
                        errorMessage = null
                        AuthCredentialHelper.onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            onAuthSuccess = {
                                isLoading = false
                                onAuthSuccess()
                            },
                            onAuthError = { msg ->
                                isLoading = false
                                errorMessage = msg
                            },
                            scope = scope,
                            onAuthCancelled = {
                                isLoading = false
                            }
                        )
                    },
                    enabled = !isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("google_sign_in_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.5.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Authenticating...")
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Sign in with Google", style = MaterialTheme.typography.labelLarge)
                    }
                }

                OutlinedButton(
                    onClick = onOpenSecurityOverview,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("login_security_info_button")
                ) {
                    Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Inspect Cryptographic Specification")
                }

                Text(
                    text = "Authentication uses verified Google Identity via Firebase Authentication and Jetpack Credential Manager. Plaintext files and private keys never leave your device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun SecurityBulletRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Screen 3: Registration & Cryptographic Vault Onboarding
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingRegistrationScreen(
    email: String,
    emailVerified: Boolean,
    initialFullName: String,
    initialUsername: String,
    actionState: ProfileActionState,
    onSubmitRegistration: (
        fullName: String,
        username: String,
        passphrase: String,
        confirmPassphrase: String,
        termsAccepted: Boolean
    ) -> Unit,
    onSignOut: () -> Unit
) {
    var fullName by remember(initialFullName) { mutableStateOf(initialFullName) }
    var username by remember(initialUsername) { mutableStateOf(initialUsername) }
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }
    var termsAccepted by remember { mutableStateOf(false) }

    val policy = remember(passphrase) { PassphraseCrypto.evaluateStrength(passphrase) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Create Vault Profile") },
                actions = {
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .testTag("onboarding_signout_button")
                    ) {
                        Text("Sign Out")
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
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = 560.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (emailVerified) Icons.Filled.MarkEmailRead else Icons.Filled.MarkEmailUnread,
                                contentDescription = null,
                                tint = if (emailVerified) VaultEmerald else VaultAmber
                            )
                            Text(
                                text = email,
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        Text(
                            text = if (emailVerified) {
                                "Verified Google Identity · Completing registration generates your device's RSA-2048 Keystore keypair."
                            } else {
                                "Email verification pending · You can complete setup now and verify before sharing."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Full Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("register_fullname_input")
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    supportingText = { Text("3-32 chars: letters, numbers, '.', '_', '-'") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("register_username_input")
                )

                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Vault Security Passphrase") },
                    supportingText = { Text("Hashed with PBKDF2-HMAC-SHA256 (100,000 iterations). Never stored in plaintext.") },
                    singleLine = true,
                    visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassphrase = !showPassphrase }) {
                            Icon(
                                imageVector = if (showPassphrase) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = "Toggle passphrase visibility"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("register_passphrase_input")
                )

                PasswordStrengthMeter(policy = policy)

                OutlinedTextField(
                    value = confirmPassphrase,
                    onValueChange = { confirmPassphrase = it },
                    label = { Text("Confirm Vault Passphrase") },
                    singleLine = true,
                    visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = confirmPassphrase.isNotEmpty() && confirmPassphrase != passphrase,
                    supportingText = {
                        if (confirmPassphrase.isNotEmpty() && confirmPassphrase != passphrase) {
                            Text("Passphrases do not match.")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("register_confirm_passphrase_input")
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(
                        checked = termsAccepted,
                        onCheckedChange = { termsAccepted = it },
                        modifier = Modifier.testTag("register_terms_checkbox")
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "I acknowledge the CipherVault Privacy Notice and understand that private RSA keys remain hardware-bound to this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (actionState.errorMessage != null) {
                    ErrorStateView(message = actionState.errorMessage)
                }

                Button(
                    onClick = {
                        onSubmitRegistration(
                            fullName,
                            username,
                            passphrase,
                            confirmPassphrase,
                            termsAccepted
                        )
                    },
                    enabled = !actionState.busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("register_submit_button")
                ) {
                    if (actionState.busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Generating Keystore Keys...")
                    } else {
                        Icon(Icons.Filled.Key, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Generate Keys & Activate Vault")
                    }
                }
            }
        }
    }
}

/**
 * Screen 4: Email Verification Status
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmailVerificationScreen(
    email: String,
    isVerified: Boolean,
    actionState: ProfileActionState,
    onRefreshStatus: () -> Unit,
    onResendVerification: () -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Email Verification") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("email_verify_back_button")) {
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background((if (isVerified) VaultEmerald else VaultAmber).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isVerified) Icons.Filled.CheckCircle else Icons.Filled.MarkEmailUnread,
                            contentDescription = null,
                            tint = if (isVerified) VaultEmerald else VaultAmber,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Text(
                        text = if (isVerified) "Email Address Verified" else "Verification Required",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    CipherBadge(text = email)
                    Text(
                        text = if (isVerified) {
                            "Your Firebase Authentication identity is verified. Encrypted file sharing and recipient key-envelope exchange are fully enabled."
                        } else {
                            "Sensitive file-sharing operations remain restricted until your Firebase Authentication email is verified."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            if (actionState.errorMessage != null) {
                ErrorStateView(message = actionState.errorMessage)
            }
            if (actionState.successMessage != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Text(
                        text = actionState.successMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            Button(
                onClick = onRefreshStatus,
                enabled = !actionState.busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("refresh_verification_button")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Refresh Verification State")
            }

            if (!isVerified) {
                OutlinedButton(
                    onClick = onResendVerification,
                    enabled = !actionState.busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("resend_verification_button")
                ) {
                    Text("Send Firebase Verification Email")
                }
            }
        }
    }
}

/**
 * Screen 5: Password & Cryptographic Key Recovery
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecoveryScreen(
    profile: UserProfile?,
    actionState: ProfileActionState,
    onRotatePassphrase: (newPassphrase: String, confirmPassphrase: String) -> Unit,
    onSyncKeystoreKeypair: () -> Unit,
    onBack: () -> Unit
) {
    var newPassphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    val policy = remember(newPassphrase) { PassphraseCrypto.evaluateStrength(newPassphrase) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Recovery & Key Protection") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("recovery_back_button")) {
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
                    Text("Account & Credential Recovery", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Your cloud authentication identity is backed by Google Identity Services via Firebase Authentication. To recover your Google account password, use Google Account Recovery. Below you can rotate your local CipherVault PBKDF2 passphrase verifier or synchronize your Android Keystore public key.",
                        style = MaterialTheme.typography.bodyMedium,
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
                    Text("Rotate Vault Passphrase", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = newPassphrase,
                        onValueChange = { newPassphrase = it },
                        label = { Text("New Vault Passphrase") },
                        singleLine = true,
                        visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPass = !showPass }) {
                                Icon(
                                    imageVector = if (showPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = "Toggle visibility"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("recovery_new_passphrase_input")
                    )
                    PasswordStrengthMeter(policy = policy)
                    OutlinedTextField(
                        value = confirmPassphrase,
                        onValueChange = { confirmPassphrase = it },
                        label = { Text("Confirm New Passphrase") },
                        singleLine = true,
                        visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("recovery_confirm_passphrase_input")
                    )
                    Button(
                        onClick = { onRotatePassphrase(newPassphrase, confirmPassphrase) },
                        enabled = !actionState.busy && profile != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("recovery_save_passphrase_button")
                    ) {
                        Text("Update Passphrase Verifier")
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Android Keystore Device Key", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (actionState.hasLocalPrivateKey) {
                            "Local RSA-2048 private key is active inside Android Keystore."
                        } else {
                            "No local RSA-2048 keypair detected on this device. Generate and publish a new public key so file owners can re-share files to this device."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onSyncKeystoreKeypair,
                        enabled = !actionState.busy && profile != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("recovery_sync_keystore_button")
                    ) {
                        Icon(Icons.Filled.Key, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Verify & Sync Device Keypair")
                    }
                }
            }

            if (actionState.errorMessage != null) {
                ErrorStateView(message = actionState.errorMessage)
            }
            if (actionState.successMessage != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Text(
                        text = actionState.successMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }
    }
}
