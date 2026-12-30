package com.example.ui.navigation

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.crypto.AesGcmCryptoEngine
import com.example.crypto.KeystoreEnvelopeManager
import com.example.data.AuthCredentialHelper
import com.example.data.FirestoreAuditLogRepository
import com.example.data.FirestoreShareRepository
import com.example.data.FirestoreUserRepository
import com.example.data.FirestoreVaultFileRepository
import com.example.data.ThemePreferencesRepository
import com.example.data.authStateFlow
import com.example.domain.DashboardStats
import com.example.domain.FilePermission
import com.example.domain.PermissionEvaluator
import com.example.domain.ShareStatus
import com.example.domain.ThemeMode
import com.example.domain.UiState
import com.example.ui.components.ErrorStateView
import com.example.ui.screens.AccessPermissionsScreen
import com.example.ui.screens.ActivityHistoryScreen
import com.example.ui.screens.EmailVerificationScreen
import com.example.ui.screens.FileDetailsScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.MyFilesScreen
import com.example.ui.screens.OnboardingRegistrationScreen
import com.example.ui.screens.RecoveryScreen
import com.example.ui.screens.SecurityInfoScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ShareFileScreen
import com.example.ui.screens.SharingHubScreen
import com.example.ui.screens.SplashAuthScreen
import com.example.ui.screens.UploadFileScreen
import com.example.ui.screens.UserProfileScreen
import com.example.ui.theme.CipherVaultTheme
import com.example.ui.viewmodel.AuditViewModel
import com.example.ui.viewmodel.SettingsViewModel
import com.example.ui.viewmodel.SharingViewModel
import com.example.ui.viewmodel.UserSessionViewModel
import com.example.ui.viewmodel.VaultViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

object Routes {
    const val DASHBOARD = "dashboard"
    const val MY_FILES = "my_files"
    const val UPLOAD_FILE = "upload_file"
    const val FILE_DETAILS = "file_details/{fileId}"
    const val SHARE_FILE = "share_file/{fileId}"
    const val SHARING_HUB = "sharing_hub/{tab}"
    const val ACCESS_PERMISSIONS = "access_permissions?fileId={fileId}"
    const val ACTIVITY = "activity"
    const val PROFILE = "profile"
    const val SETTINGS = "settings"
    const val SECURITY_INFO = "security_info"
    const val EMAIL_VERIFY = "email_verify"
    const val RECOVERY = "recovery"

    fun fileDetails(fileId: String) = "file_details/$fileId"
    fun shareFile(fileId: String) = "share_file/$fileId"
    fun sharingHub(tab: Int = 0) = "sharing_hub/$tab"
    fun accessPermissions(fileId: String? = null) =
        if (fileId != null) "access_permissions?fileId=$fileId" else "access_permissions"
}

private data class TopLevelDestination(
    val route: String,
    val matchPrefix: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val TopLevelDestinations = listOf(
    TopLevelDestination(Routes.DASHBOARD, Routes.DASHBOARD, "Home", Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "nav_home"),
    TopLevelDestination(Routes.MY_FILES, Routes.MY_FILES, "Vault", Icons.Filled.Folder, Icons.Outlined.Folder, "nav_vault"),
    TopLevelDestination(Routes.sharingHub(0), "sharing_hub", "Sharing", Icons.Filled.Share, Icons.Outlined.Share, "nav_sharing"),
    TopLevelDestination(Routes.ACTIVITY, Routes.ACTIVITY, "Activity", Icons.Filled.History, Icons.Outlined.History, "nav_activity")
)

@Composable
fun CipherVaultApp(auth: FirebaseAuth = Firebase.auth) {
    val context = LocalContext.current
    val settingsViewModel: SettingsViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                SettingsViewModel(ThemePreferencesRepository(app.applicationContext))
            }
        }
    )
    val settingsState by settingsViewModel.settingsState.collectAsStateWithLifecycle()
    val darkTheme = when (settingsState.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    var showPreAuthSecurityInfo by remember { mutableStateOf(false) }

    CipherVaultTheme(darkTheme = darkTheme) {
        val user = currentUser
        if (user == null) {
            if (showPreAuthSecurityInfo) {
                SecurityInfoScreen(onBack = { showPreAuthSecurityInfo = false })
            } else {
                LoginScreen(
                    onAuthSuccess = {},
                    onOpenSecurityOverview = { showPreAuthSecurityInfo = true }
                )
            }
        } else {
            key(user.uid) {
                AuthenticatedVaultShell(
                    firebaseUser = user,
                    settingsViewModel = settingsViewModel
                )
            }
        }
    }
}

@Composable
private fun AuthenticatedVaultShell(
    firebaseUser: FirebaseUser,
    settingsViewModel: SettingsViewModel
) {
    val uid = firebaseUser.uid
    val email = firebaseUser.email.orEmpty()
    val displayName = firebaseUser.displayName.orEmpty()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val sessionViewModel: UserSessionViewModel = viewModel(
        key = "session_$uid",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                val crypto = AesGcmCryptoEngine()
                UserSessionViewModel(
                    currentUserId = uid,
                    userEmail = email,
                    defaultDisplayName = displayName,
                    initialEmailVerified = firebaseUser.isEmailVerified,
                    userRepository = FirestoreUserRepository(db),
                    auditLogRepository = FirestoreAuditLogRepository(db),
                    cryptoEngine = crypto,
                    envelopeKeyManager = KeystoreEnvelopeManager(crypto)
                )
            }
        }
    )

    val vaultViewModel: VaultViewModel = viewModel(
        key = "vault_$uid",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                val crypto = AesGcmCryptoEngine()
                VaultViewModel(
                    currentUserId = uid,
                    userEmail = email,
                    fileRepository = FirestoreVaultFileRepository(db),
                    shareRepository = FirestoreShareRepository(db),
                    auditLogRepository = FirestoreAuditLogRepository(db),
                    cryptoEngine = crypto,
                    envelopeKeyManager = KeystoreEnvelopeManager(crypto)
                )
            }
        }
    )

    val sharingViewModel: SharingViewModel = viewModel(
        key = "sharing_$uid",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                val crypto = AesGcmCryptoEngine()
                SharingViewModel(
                    currentUserId = uid,
                    userEmail = email,
                    userRepository = FirestoreUserRepository(db),
                    fileRepository = FirestoreVaultFileRepository(db),
                    shareRepository = FirestoreShareRepository(db),
                    auditLogRepository = FirestoreAuditLogRepository(db),
                    cryptoEngine = crypto,
                    envelopeKeyManager = KeystoreEnvelopeManager(crypto)
                )
            }
        }
    )

    val auditViewModel: AuditViewModel = viewModel(
        key = "audit_$uid",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                AuditViewModel(
                    currentUserId = uid,
                    auditLogRepository = FirestoreAuditLogRepository(db)
                )
            }
        }
    )

    val profileState by sessionViewModel.profileState.collectAsStateWithLifecycle()
    val profileActionState by sessionViewModel.actionState.collectAsStateWithLifecycle()
    val isEmailVerified by sessionViewModel.emailVerified.collectAsStateWithLifecycle()
    val ownedFilesState by vaultViewModel.ownedFilesState.collectAsStateWithLifecycle()
    val sharedWithMeState by vaultViewModel.sharedWithMeFilesState.collectAsStateWithLifecycle()
    val transferProgress by vaultViewModel.transferProgress.collectAsStateWithLifecycle()
    val vaultFeedback by vaultViewModel.feedback.collectAsStateWithLifecycle()
    val decryptedPayload by vaultViewModel.decryptedPayload.collectAsStateWithLifecycle()
    val outboundSharesState by sharingViewModel.outboundSharesState.collectAsStateWithLifecycle()
    val inboundSharesState by sharingViewModel.inboundSharesState.collectAsStateWithLifecycle()
    val lookupState by sharingViewModel.lookupState.collectAsStateWithLifecycle()
    val shareFeedback by sharingViewModel.feedback.collectAsStateWithLifecycle()
    val auditLogsState by auditViewModel.auditLogsState.collectAsStateWithLifecycle()
    val settingsState by settingsViewModel.settingsState.collectAsStateWithLifecycle()

    val performSignOut: () -> Unit = {
        vaultViewModel.clearDecryptedMemoryCache()
        AuthCredentialHelper.signOut(
            credentialManager = credentialManager,
            scope = scope,
            onBeforeSignOut = { sessionViewModel.recordLogoutEvent() }
        )
    }

    when (val state = profileState) {
        UiState.Loading -> {
            SplashAuthScreen(statusText = "Loading encrypted vault profile...")
        }
        is UiState.Error -> {
            Box(Modifier.fillMaxSize().padding(24.dp)) {
                ErrorStateView(
                    message = state.message,
                    onRetry = performSignOut
                )
            }
        }
        is UiState.Success -> {
            val profile = state.data
            if (profile == null || !profile.onboardingCompleted) {
                OnboardingRegistrationScreen(
                    email = email,
                    emailVerified = isEmailVerified,
                    initialFullName = sessionViewModel.suggestedDisplayName(),
                    initialUsername = sessionViewModel.suggestedUsername(),
                    actionState = profileActionState,
                    onSubmitRegistration = { fullName, username, pass, confirmPass, accepted ->
                        sessionViewModel.completeOnboardingRegistration(
                            fullName = fullName,
                            username = username,
                            passphrase = pass,
                            confirmPassphrase = confirmPass,
                            termsAccepted = accepted
                        )
                    },
                    onSignOut = performSignOut
                )
            } else {
                val navController = rememberNavController()
                val snackbarHostState = remember { SnackbarHostState() }
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = navBackStackEntry?.destination?.route.orEmpty()

                LaunchedEffect(vaultFeedback.message) {
                    vaultFeedback.message?.let {
                        snackbarHostState.showSnackbar(it)
                        vaultViewModel.clearFeedback()
                    }
                }
                LaunchedEffect(shareFeedback.message) {
                    shareFeedback.message?.let {
                        snackbarHostState.showSnackbar(it)
                        sharingViewModel.clearFeedback()
                    }
                }

                val ownedFiles = (ownedFilesState as? UiState.Success)?.data.orEmpty()
                val sharedWithMeFiles = (sharedWithMeState as? UiState.Success)?.data.orEmpty()
                val outboundShares = (outboundSharesState as? UiState.Success)?.data.orEmpty()
                val inboundShares = (inboundSharesState as? UiState.Success)?.data.orEmpty()
                val auditLogs = (auditLogsState as? UiState.Success)?.data.orEmpty()

                val dashboardStats = remember(ownedFiles, outboundShares, inboundShares) {
                    val activeInbound = inboundShares.count { PermissionEvaluator.effectiveShareStatus(it) == ShareStatus.ACTIVE }
                    val activeOutbound = outboundShares.count { PermissionEvaluator.effectiveShareStatus(it) == ShareStatus.ACTIVE }
                    val distinctSharedFiles = outboundShares
                        .filter { PermissionEvaluator.effectiveShareStatus(it) == ShareStatus.ACTIVE }
                        .map { it.fileId }
                        .distinct()
                        .size
                    DashboardStats(
                        totalFiles = ownedFiles.size + activeInbound,
                        encryptedFiles = ownedFiles.size,
                        sharedByUser = distinctSharedFiles,
                        receivedFiles = activeInbound,
                        activeShares = activeOutbound
                    )
                }

                val isTopLevelRoute = TopLevelDestinations.any { currentRoute.startsWith(it.matchPrefix) }

                val navigateTopLevel: (String) -> Unit = { route ->
                    navController.navigate(route) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useNavigationRail = maxWidth >= 600.dp

                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            if (isTopLevelRoute && !useNavigationRail) {
                                NavigationBar {
                                    TopLevelDestinations.forEach { dest ->
                                        val selected = currentRoute.startsWith(dest.matchPrefix)
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { navigateTopLevel(dest.route) },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                    contentDescription = dest.label
                                                )
                                            },
                                            label = { Text(dest.label) },
                                            modifier = Modifier.testTag(dest.testTag)
                                        )
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            if (isTopLevelRoute && useNavigationRail) {
                                NavigationRail {
                                    TopLevelDestinations.forEach { dest ->
                                        val selected = currentRoute.startsWith(dest.matchPrefix)
                                        NavigationRailItem(
                                            selected = selected,
                                            onClick = { navigateTopLevel(dest.route) },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                    contentDescription = dest.label
                                                )
                                            },
                                            label = { Text(dest.label) },
                                            modifier = Modifier.testTag(dest.testTag)
                                        )
                                    }
                                }
                            }

                            NavHost(
                                navController = navController,
                                startDestination = Routes.DASHBOARD,
                                modifier = Modifier.weight(1f)
                            ) {
                                composable(Routes.DASHBOARD) {
                                    HomeDashboardScreen(
                                        profile = profile,
                                        stats = dashboardStats,
                                        recentLogs = auditLogs,
                                        hasLocalKey = profileActionState.hasLocalPrivateKey,
                                        onNavigateToUpload = { navController.navigate(Routes.UPLOAD_FILE) },
                                        onNavigateToMyFiles = { navigateTopLevel(Routes.MY_FILES) },
                                        onNavigateToSharedFiles = { navigateTopLevel(Routes.sharingHub(1)) },
                                        onNavigateToReceivedFiles = { navigateTopLevel(Routes.sharingHub(0)) },
                                        onNavigateToActivity = { navigateTopLevel(Routes.ACTIVITY) },
                                        onNavigateToProfile = { navController.navigate(Routes.PROFILE) },
                                        onNavigateToSettings = { navController.navigate(Routes.SETTINGS) },
                                        onNavigateToSecurityInfo = { navController.navigate(Routes.SECURITY_INFO) },
                                        onNavigateToEmailVerify = { navController.navigate(Routes.EMAIL_VERIFY) }
                                    )
                                }

                                composable(Routes.MY_FILES) {
                                    MyFilesScreen(
                                        filesState = ownedFilesState,
                                        onOpenFile = { file -> navController.navigate(Routes.fileDetails(file.id)) },
                                        onUploadFile = { navController.navigate(Routes.UPLOAD_FILE) }
                                    )
                                }

                                composable(Routes.UPLOAD_FILE) {
                                    UploadFileScreen(
                                        profile = profile,
                                        transferProgress = transferProgress,
                                        feedback = vaultFeedback,
                                        onEncryptAndUpload = { name, mime, desc, bytes ->
                                            vaultViewModel.encryptAndUploadFile(
                                                profile = profile,
                                                fileName = name,
                                                mimeType = mime,
                                                description = desc,
                                                plaintextBytes = bytes,
                                                onUploaded = { fileId ->
                                                    navController.popBackStack()
                                                    navController.navigate(Routes.fileDetails(fileId))
                                                }
                                            )
                                        },
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(
                                    route = Routes.FILE_DETAILS,
                                    arguments = listOf(navArgument("fileId") { type = NavType.StringType })
                                ) { backStack ->
                                    val fileId = backStack.arguments?.getString("fileId").orEmpty()
                                    val file = ownedFiles.firstOrNull { it.id == fileId }
                                        ?: sharedWithMeFiles.firstOrNull { it.id == fileId }
                                    val inboundShare = inboundShares.firstOrNull { it.fileId == fileId }

                                    FileDetailsScreen(
                                        currentUserId = uid,
                                        file = file,
                                        shareRecord = inboundShare,
                                        decryptedPayload = decryptedPayload,
                                        transferProgress = transferProgress,
                                        feedback = vaultFeedback,
                                        onDecryptView = { target, share ->
                                            vaultViewModel.downloadAndDecryptFile(target, share, FilePermission.VIEW)
                                        },
                                        onDecryptExport = { target, share, onReady ->
                                            vaultViewModel.downloadAndDecryptFile(target, share, FilePermission.DOWNLOAD, onReady)
                                        },
                                        onUpdateMetadata = { target, share, newName, newDesc ->
                                            vaultViewModel.updateMetadata(target, share, newName, newDesc)
                                        },
                                        onShareFile = { target ->
                                            sharingViewModel.resetLookup()
                                            navController.navigate(Routes.shareFile(target.id))
                                        },
                                        onManageAccess = { target ->
                                            navController.navigate(Routes.accessPermissions(target.id))
                                        },
                                        onDeleteFile = { target ->
                                            vaultViewModel.deleteFile(target) {
                                                navController.popBackStack()
                                            }
                                        },
                                        onClearDecrypted = { vaultViewModel.clearDecryptedMemoryCache() },
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(
                                    route = Routes.SHARE_FILE,
                                    arguments = listOf(navArgument("fileId") { type = NavType.StringType })
                                ) { backStack ->
                                    val fileId = backStack.arguments?.getString("fileId").orEmpty()
                                    val file = ownedFiles.firstOrNull { it.id == fileId }
                                        ?: sharedWithMeFiles.firstOrNull { it.id == fileId }
                                    val sourceShare = inboundShares.firstOrNull { it.fileId == fileId }

                                    ShareFileScreen(
                                        file = file,
                                        emailVerified = isEmailVerified,
                                        lookupState = lookupState,
                                        feedback = shareFeedback,
                                        onLookupEmail = { sharingViewModel.lookupRecipientByEmail(it) },
                                        onConfirmShare = { target, recipient, recipientEmail, perms, expiry ->
                                            sharingViewModel.shareFileWithRecipient(
                                                file = target,
                                                sourceShareIfResharing = sourceShare,
                                                recipient = recipient,
                                                recipientEmail = recipientEmail,
                                                permissions = perms,
                                                expiryOption = expiry,
                                                emailVerified = isEmailVerified,
                                                onShared = { navController.popBackStack() }
                                            )
                                        },
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(
                                    route = Routes.SHARING_HUB,
                                    arguments = listOf(navArgument("tab") { type = NavType.IntType; defaultValue = 0 })
                                ) { backStack ->
                                    val tab = backStack.arguments?.getInt("tab") ?: 0
                                    SharingHubScreen(
                                        initialTab = tab,
                                        inboundSharesState = inboundSharesState,
                                        outboundSharesState = outboundSharesState,
                                        onOpenReceivedFile = { share ->
                                            navController.navigate(Routes.fileDetails(share.fileId))
                                        },
                                        onOpenManageAccess = { fileId ->
                                            navController.navigate(Routes.accessPermissions(fileId))
                                        }
                                    )
                                }

                                composable(
                                    route = Routes.ACCESS_PERMISSIONS,
                                    arguments = listOf(navArgument("fileId") {
                                        type = NavType.StringType
                                        nullable = true
                                        defaultValue = null
                                    })
                                ) { backStack ->
                                    val filterId = backStack.arguments?.getString("fileId")
                                    AccessPermissionsScreen(
                                        filterFileId = filterId,
                                        ownedFiles = ownedFiles,
                                        outboundSharesState = outboundSharesState,
                                        feedback = shareFeedback,
                                        onModifyShare = { targetFile, share, perms, expiry ->
                                            sharingViewModel.updateExistingSharePermissions(targetFile, share, perms, expiry)
                                        },
                                        onRevokeShare = { targetFile, share ->
                                            sharingViewModel.revokeAccess(targetFile, share)
                                        },
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(Routes.ACTIVITY) {
                                    ActivityHistoryScreen(logsState = auditLogsState)
                                }

                                composable(Routes.PROFILE) {
                                    UserProfileScreen(
                                        profile = profile,
                                        actionState = profileActionState,
                                        onUpdateProfile = { current, name, uname ->
                                            sessionViewModel.updateProfileDetails(current, name, uname)
                                        },
                                        onNavigateToEmailVerify = { navController.navigate(Routes.EMAIL_VERIFY) },
                                        onNavigateToRecovery = { navController.navigate(Routes.RECOVERY) },
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(Routes.SETTINGS) {
                                    SettingsScreen(
                                        settingsState = settingsState,
                                        onSelectTheme = { settingsViewModel.setThemeMode(it) },
                                        onTogglePassphraseGuard = { settingsViewModel.setRequirePassphrase(it) },
                                        onClearDecryptedCache = { vaultViewModel.clearDecryptedMemoryCache() },
                                        onNavigateToSecurityInfo = { navController.navigate(Routes.SECURITY_INFO) },
                                        onNavigateToRecovery = { navController.navigate(Routes.RECOVERY) },
                                        onSignOut = performSignOut,
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(Routes.SECURITY_INFO) {
                                    SecurityInfoScreen(onBack = { navController.popBackStack() })
                                }

                                composable(Routes.EMAIL_VERIFY) {
                                    EmailVerificationScreen(
                                        email = email,
                                        isVerified = isEmailVerified,
                                        actionState = profileActionState,
                                        onRefreshStatus = {
                                            sessionViewModel.refreshEmailVerification(firebaseUser, profile)
                                        },
                                        onResendVerification = {
                                            sessionViewModel.sendVerificationEmail(firebaseUser)
                                        },
                                        onBack = { navController.popBackStack() }
                                    )
                                }

                                composable(Routes.RECOVERY) {
                                    RecoveryScreen(
                                        profile = profile,
                                        actionState = profileActionState,
                                        onRotatePassphrase = { newPass, confirmPass ->
                                            sessionViewModel.updateVaultPassphrase(profile, newPass, confirmPass)
                                        },
                                        onSyncKeystoreKeypair = {
                                            sessionViewModel.ensureOrRegenerateDeviceKeypair(profile)
                                        },
                                        onBack = { navController.popBackStack() }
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
