package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.example.data.VaultSettingsState
import com.example.domain.AuditLogRecord
import com.example.domain.DashboardStats
import com.example.domain.EncryptedFileRecord
import com.example.domain.SharePermissionRecord
import com.example.domain.ThemeMode
import com.example.domain.UiState
import com.example.domain.UserLookupEntry
import com.example.domain.UserProfile
import com.example.ui.screens.AccessPermissionsScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.OnboardingRegistrationScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ShareFileScreen
import com.example.ui.theme.CipherVaultTheme
import com.example.ui.viewmodel.ProfileActionState
import com.example.ui.viewmodel.RecipientLookupState
import com.example.ui.viewmodel.ShareActionFeedback
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CipherVaultRobolectricUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `onboarding registration form captures inputs and submits valid profile`() {
        var submitted = false
        composeRule.setContent {
            CipherVaultTheme(darkTheme = true) {
                OnboardingRegistrationScreen(
                    email = "alice@university.edu",
                    emailVerified = true,
                    initialFullName = "",
                    initialUsername = "",
                    actionState = ProfileActionState(),
                    onSubmitRegistration = { name, uname, pass, confirm, accepted ->
                        if (name == "Alice Researcher" && uname == "alice_vault" && pass == confirm && accepted) {
                            submitted = true
                        }
                    },
                    onSignOut = {}
                )
            }
        }

        composeRule.onNodeWithTag("register_fullname_input").performTextInput("Alice Researcher")
        composeRule.onNodeWithTag("register_username_input").performTextInput("alice_vault")
        composeRule.onNodeWithTag("register_passphrase_input").performTextInput("SecureVault#2026!")
        composeRule.onNodeWithTag("register_confirm_passphrase_input").performScrollTo().performTextInput("SecureVault#2026!")
        composeRule.onNodeWithTag("register_terms_checkbox").performScrollTo().performClick()
        composeRule.onNodeWithTag("register_submit_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertTrue("Expected registration submission callback to fire", submitted)
    }

    @Test
    fun `home dashboard renders live statistics and triggers upload navigation`() {
        var uploadClicked = false
        val profile = UserProfile(
            uid = "u1",
            fullName = "Alice Owner",
            username = "alice",
            email = "alice@university.edu",
            emailVerified = true,
            keyFingerprint = "AA:BB:CC:DD:EE:FF"
        )
        val stats = DashboardStats(
            totalFiles = 7,
            encryptedFiles = 5,
            sharedByUser = 3,
            receivedFiles = 2
        )
        val logs = listOf(
            AuditLogRecord(
                id = "l1",
                actorUid = "u1",
                eventType = "FILE_ENCRYPTED",
                status = "SUCCESS",
                summary = "Encrypted dataset.pdf with AES-256-GCM"
            )
        )

        composeRule.setContent {
            CipherVaultTheme(darkTheme = true) {
                HomeDashboardScreen(
                    profile = profile,
                    stats = stats,
                    recentLogs = logs,
                    hasLocalKey = true,
                    onNavigateToUpload = { uploadClicked = true },
                    onNavigateToMyFiles = {},
                    onNavigateToSharedFiles = {},
                    onNavigateToReceivedFiles = {},
                    onNavigateToActivity = {},
                    onNavigateToProfile = {},
                    onNavigateToSettings = {},
                    onNavigateToSecurityInfo = {},
                    onNavigateToEmailVerify = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Vault Keystore Armed").assertIsDisplayed()
        composeRule.onNodeWithTag("metric_total_files").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_upload_cta").performClick()
        composeRule.waitForIdle()

        assertTrue(uploadClicked)
    }

    @Test
    fun `share file flow displays recipient fingerprint and opens confirmation review dialog`() {
        var confirmed = false
        val file = EncryptedFileRecord(
            id = "f1",
            ownerId = "alice",
            fileName = "thesis.pdf",
            originalSizeBytes = 20480L
        )
        val recipient = UserLookupEntry(
            uid = "bob",
            displayName = "Bob Reviewer",
            username = "bob_rev",
            keyFingerprint = "11:22:33:44:55:66"
        )

        composeRule.setContent {
            CipherVaultTheme(darkTheme = true) {
                ShareFileScreen(
                    file = file,
                    emailVerified = true,
                    lookupState = RecipientLookupState(
                        queryEmail = "bob@university.edu",
                        foundRecipient = recipient
                    ),
                    feedback = ShareActionFeedback(),
                    onLookupEmail = {},
                    onConfirmShare = { _, _, _, _, _ -> confirmed = true },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Bob Reviewer").assertIsDisplayed()
        composeRule.onNodeWithTag("share_review_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_share_dialog_button").performClick()
        composeRule.waitForIdle()

        assertTrue(confirmed)
    }

    @Test
    fun `access permissions screen confirms revocation before invoking handler`() {
        var revoked = false
        val file = EncryptedFileRecord(id = "f1", ownerId = "alice", fileName = "lab.pdf")
        val share = SharePermissionRecord(
            id = "f1_bob",
            fileId = "f1",
            fileName = "lab.pdf",
            ownerId = "alice",
            recipientUid = "bob",
            recipientName = "Bob Reviewer",
            recipientEmail = "bob@university.edu",
            permissions = listOf("VIEW"),
            status = "ACTIVE"
        )

        composeRule.setContent {
            CipherVaultTheme(darkTheme = true) {
                AccessPermissionsScreen(
                    filterFileId = "f1",
                    ownedFiles = listOf(file),
                    outboundSharesState = UiState.Success(listOf(share)),
                    feedback = ShareActionFeedback(),
                    onModifyShare = { _, _, _, _ -> },
                    onRevokeShare = { _, _ -> revoked = true },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("revoke_share_button_f1_bob").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_dialog_button").performClick()
        composeRule.waitForIdle()

        assertTrue(revoked)
    }

    @Test
    fun `settings screen opens sign-out confirmation dialog and invokes sign-out`() {
        var signedOut = false
        composeRule.setContent {
            CipherVaultTheme(darkTheme = true) {
                SettingsScreen(
                    settingsState = VaultSettingsState(themeMode = ThemeMode.DARK),
                    onSelectTheme = {},
                    onTogglePassphraseGuard = {},
                    onClearDecryptedCache = {},
                    onNavigateToSecurityInfo = {},
                    onNavigateToRecovery = {},
                    onSignOut = { signedOut = true },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_logout_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_dialog_button").performClick()
        composeRule.waitForIdle()

        assertTrue(signedOut)
    }
}
