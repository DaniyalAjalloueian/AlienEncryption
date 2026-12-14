package com.daniyal.alienencryption

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ApplicationProvider
import com.daniyal.alienencryption.crypto.EncryptionMode
import com.daniyal.alienencryption.crypto.MediaVaultEngine
import com.daniyal.alienencryption.data.AlienPreferences
import com.daniyal.alienencryption.i18n.AppLang
import com.daniyal.alienencryption.ui.AlienEncryptionApp
import com.daniyal.alienencryption.ui.MainViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Before
  fun resetTestState() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    MediaVaultEngine.wipeEntireVault(context)
    context.getSharedPreferences("alien_app_lock_sync", Context.MODE_PRIVATE).edit().clear().commit()
    runBlocking {
      val prefs = AlienPreferences(context)
      prefs.setLang(AppLang.EN)
      prefs.setMode(EncryptionMode.AES)
      prefs.setDarkTheme(true)
      prefs.setAlienScript(true)
      prefs.clearVault()
      prefs.setAppLockBio(false)
      prefs.setMediaVaultBio(false, null)
    }
  }

  private fun launchApp(): MainViewModel {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val vm = MainViewModel(app)
    composeTestRule.setContent { AlienEncryptionApp(vm = vm) }
    composeTestRule.waitForIdle()
    return vm
  }

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun readAppNameFromContext() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Alien Encryption", appName)
  }

  @Test
  fun uiRendersMobileTabsAndEncryptsMessageWithHexKey() {
    launchApp()

    composeTestRule.onNodeWithText("🛸 Alien Encryption").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_message").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_files").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_keys").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_exchange").assertIsDisplayed()
    composeTestRule.onNodeWithTag("active_key_banner").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_keys").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tab_aes").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tab_rsa").assertIsDisplayed()
    composeTestRule.onNodeWithTag("random_key_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("nav_message").performClick()
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithTag("message_input_field")
      .performScrollTo()
      .performTextInput("Hello from Robolectric")
    composeTestRule.onNodeWithTag("encrypt_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("nav_exchange").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("kx_make_offer_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("app_footer_credit").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Made With ❤️ by Daniyal").assertIsDisplayed()
  }

  @Test
  fun quickKeySheetOpensFromActiveKeyBanner() {
    launchApp()

    composeTestRule.onNodeWithTag("active_key_banner").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("sheet_tab_aes").assertIsDisplayed()
    composeTestRule.onNodeWithTag("sheet_tab_rsa").assertIsDisplayed()
    composeTestRule.onNodeWithTag("sheet_secret_key_input").assertIsDisplayed()
  }

  @Test
  fun keyExchangeQrShowHasCopyButtonAndRsaModeIsPreservedAcrossTabs() {
    launchApp()

    // Select RSA mode on Keys tab
    composeTestRule.onNodeWithTag("nav_keys").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tab_rsa").performClick()
    composeTestRule.waitForIdle()

    // Visit Exchange tab, generate offer, open QR dialog, test Copy QR button
    composeTestRule.onNodeWithTag("nav_exchange").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("kx_make_offer_button").performScrollTo().performClick()
    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("Offer ready", substring = true)).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("kx_qr_offer_button").performScrollTo().performClick()
    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("copy_qr_image_button")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("copy_qr_image_button").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("qr_show_close_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()

    // Return to Keys tab and verify RSA mode stayed selected (private_key_input present)
    composeTestRule.onNodeWithTag("nav_keys").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("private_key_input").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun mediaVaultSetupAndMultiEntryPasswordVaultUiFlows() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    com.daniyal.alienencryption.crypto.MediaVaultEngine.wipeEntireVault(context)

    launchApp()

    // Navigate to Vault tab and create Media Vault password
    composeTestRule.onNodeWithTag("nav_vault").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("media_vault_create_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("vault_pw1_input").performTextInput("media1234")
    composeTestRule.onNodeWithTag("vault_pw2_input").performTextInput("media1234")
    composeTestRule.onNodeWithTag("vault_continue_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("media_vault_add_button")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("media_vault_add_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("media_vault_add_files_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("media_vault_lock_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("media_vault_unlock_button").performScrollTo().assertIsDisplayed()

    // Test multi-entry Password Vault on Keys -> AES tab
    composeTestRule.onNodeWithTag("nav_keys").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tab_aes").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("vault_add_entry_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("vault_pw1_input").performTextInput("pwvault12")
    composeTestRule.onNodeWithTag("vault_pw2_input").performTextInput("pwvault12")
    composeTestRule.onNodeWithTag("vault_continue_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("vault_entry_label_input")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("vault_entry_label_input").performTextInput("Backup Key")
    composeTestRule.onNodeWithTag("vault_entry_secret_input").performTextInput("super-secret-pass-99")
    composeTestRule.onNodeWithTag("vault_entry_save_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("vault_entry_card_0")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("vault_entry_card_0").performScrollTo().assertIsDisplayed()
    com.daniyal.alienencryption.crypto.MediaVaultEngine.wipeEntireVault(context)
  }

  @Test
  fun fingerprintUnlockOptionsAreDisabledByDefaultInKeysAndVaultTabs() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    com.daniyal.alienencryption.crypto.MediaVaultEngine.wipeEntireVault(context)

    launchApp()

    composeTestRule.onNodeWithTag("nav_keys").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("app_lock_bio_switch").performScrollTo().assertIsDisplayed().assertIsOff()
    composeTestRule.onNodeWithTag("pw_vault_bio_switch").performScrollTo().assertIsDisplayed().assertIsOff()
    composeTestRule.onNodeWithTag("keys_media_vault_bio_switch").performScrollTo().assertIsDisplayed().assertIsOff()

    composeTestRule.onNodeWithTag("nav_vault").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("media_vault_create_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("vault_pw1_input").performTextInput("media1234")
    composeTestRule.onNodeWithTag("vault_pw2_input").performTextInput("media1234")
    composeTestRule.onNodeWithTag("vault_continue_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("media_vault_tab_bio_switch")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("media_vault_tab_bio_switch").performScrollTo().assertIsDisplayed().assertIsOff()
  }

  @Test
  fun deletingPasswordVaultAndMediaVaultRequiresCorrectPassword() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    com.daniyal.alienencryption.crypto.MediaVaultEngine.wipeEntireVault(context)
    kotlinx.coroutines.runBlocking { com.daniyal.alienencryption.data.AlienPreferences(context).clearVault() }

    launchApp()

    // 1. Create Media Vault, test wrong password then correct password to delete it
    composeTestRule.onNodeWithTag("nav_vault").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("media_vault_create_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("vault_pw1_input").performTextInput("media1234")
    composeTestRule.onNodeWithTag("vault_pw2_input").performTextInput("media1234")
    composeTestRule.onNodeWithTag("vault_continue_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("media_vault_delete_vault_button")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("media_vault_delete_vault_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // Wrong password keeps vault intact and shows error in dialog
    composeTestRule.onNodeWithTag("vault_pw1_input").performTextInput("wrongpass1")
    composeTestRule.onNodeWithTag("vault_continue_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("Wrong vault password.")).fetchSemanticsNodes().isNotEmpty()
    }

    // Correct password deletes Media Vault
    composeTestRule.onNodeWithTag("vault_pw1_input").performTextReplacement("media1234")
    composeTestRule.onNodeWithTag("vault_continue_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("media_vault_create_button")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("media_vault_create_button").performScrollTo().assertIsDisplayed()

    // 2. Create Password Vault + entry, test wrong password then correct password to remove it
    composeTestRule.onNodeWithTag("nav_keys").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tab_aes").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("vault_add_entry_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("vault_pw1_input").performTextInput("pwvault12")
    composeTestRule.onNodeWithTag("vault_pw2_input").performTextInput("pwvault12")
    composeTestRule.onNodeWithTag("vault_continue_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("vault_entry_label_input")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("vault_entry_label_input").performTextInput("Delete Test")
    composeTestRule.onNodeWithTag("vault_entry_secret_input").performTextInput("secret-to-remove")
    composeTestRule.onNodeWithTag("vault_entry_save_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("vault_entry_card_0")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("master_forget_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // Wrong password keeps vault intact
    composeTestRule.onNodeWithTag("vault_pw1_input").performTextInput("wrongpw99")
    composeTestRule.onNodeWithTag("vault_continue_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("Wrong vault password.")).fetchSemanticsNodes().isNotEmpty()
    }

    // Correct password removes Password Vault
    composeTestRule.onNodeWithTag("vault_pw1_input").performTextReplacement("pwvault12")
    composeTestRule.onNodeWithTag("vault_continue_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("master_forget_button")).fetchSemanticsNodes().isEmpty()
    }
  }

  @Test
  fun rsaKeysCanBeSavedToPasswordVaultAndRestored() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    com.daniyal.alienencryption.crypto.MediaVaultEngine.wipeEntireVault(context)
    kotlinx.coroutines.runBlocking { com.daniyal.alienencryption.data.AlienPreferences(context).clearVault() }

    launchApp()

    composeTestRule.onNodeWithTag("nav_keys").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tab_rsa").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("generate_rsa_button").performScrollTo().performClick()
    composeTestRule.waitUntil(timeoutMillis = 15_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("Key pair ready.")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("save_pub_pem_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("save_priv_pem_button").performScrollTo().assertIsDisplayed()

    composeTestRule.onNodeWithTag("save_rsa_to_vault_button").performScrollTo().performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("vault_pw1_input")).fetchSemanticsNodes().isNotEmpty()
    }

    composeTestRule.onNodeWithTag("vault_pw1_input").performTextInput("rsavault1")
    composeTestRule.onNodeWithTag("vault_pw2_input").performTextInput("rsavault1")
    composeTestRule.onNodeWithTag("vault_continue_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("vault_entry_save_button")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("vault_entry_label_input").performTextReplacement("My RSA Pair")
    composeTestRule.onNodeWithTag("vault_entry_save_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("vault_entry_card_0")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("vault_entry_card_0").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("vault_use_entry_0").performScrollTo().performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun statusMessageTranslatesToPersianAndClearsOnTabChange() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    com.daniyal.alienencryption.crypto.MediaVaultEngine.wipeEntireVault(context)
    kotlinx.coroutines.runBlocking { com.daniyal.alienencryption.data.AlienPreferences(context).clearVault() }

    launchApp()

    // Generate RSA key pair on Keys tab -> green status message appears in English
    composeTestRule.onNodeWithTag("nav_keys").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tab_rsa").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("generate_rsa_button").performScrollTo().performClick()

    composeTestRule.waitUntil(timeoutMillis = 15_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("Key pair ready.")).fetchSemanticsNodes().isNotEmpty()
    }

    // Switch language to Persian -> status message immediately re-translates
    composeTestRule.onNodeWithTag("top_lang_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("جفت‌کلید آماده است.")).fetchSemanticsNodes().isNotEmpty()
    }

    // Change tabs -> status message clears
    composeTestRule.onNodeWithTag("nav_files").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("جفت‌کلید آماده است.")).fetchSemanticsNodes().isEmpty()
    }
  }

  @Test
  fun nativePickerButtonsLaunchWithoutOpeningBuiltInBrowser() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    com.daniyal.alienencryption.crypto.MediaVaultEngine.wipeEntireVault(context)
    kotlinx.coroutines.runBlocking { com.daniyal.alienencryption.data.AlienPreferences(context).clearVault() }

    try {
      launchApp()

      // Files tab: native Android document/tree pickers launch without opening built-in browser
      composeTestRule.onNodeWithTag("nav_files").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("fz_add_files_button").performScrollTo().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("inapp_picker_title").assertDoesNotExist()
      composeTestRule.onNodeWithTag("fz_add_folder_button").performScrollTo().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("inapp_picker_title").assertDoesNotExist()

      // Keys tab -> RSA -> native Import .pem
      composeTestRule.onNodeWithTag("nav_keys").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("tab_rsa").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("import_pem_button").performScrollTo().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("inapp_picker_title").assertDoesNotExist()

      // Vault tab -> create vault -> native Photo Picker & Files picker
      composeTestRule.onNodeWithTag("nav_vault").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("media_vault_create_button").performScrollTo().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("vault_pw1_input").performTextInput("media1234")
      composeTestRule.onNodeWithTag("vault_pw2_input").performTextInput("media1234")
      composeTestRule.onNodeWithTag("vault_continue_button").performClick()

      composeTestRule.waitUntil(timeoutMillis = 10_000) {
        composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("media_vault_add_button")).fetchSemanticsNodes().isNotEmpty()
      }
      composeTestRule.onNodeWithTag("media_vault_add_button").performScrollTo().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("inapp_picker_title").assertDoesNotExist()
      composeTestRule.onNodeWithTag("media_vault_add_files_button").performScrollTo().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("inapp_picker_title").assertDoesNotExist()
    } finally {
      com.daniyal.alienencryption.crypto.MediaVaultEngine.wipeEntireVault(context)
    }
  }

  @Test
  fun missingSystemPickerDialogLetsUserOpenAppBrowserOrCancel() {
    val vm = launchApp()

    vm.promptNoFilePicker(com.daniyal.alienencryption.ui.InAppPickerTarget.FILES)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("No system file picker found").assertIsDisplayed()
    composeTestRule.onNodeWithTag("confirm_ok_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("inapp_picker_title").assertIsDisplayed()
    composeTestRule.onNodeWithTag("inapp_picker_cancel_button").performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun scanQrRequestsCameraPermissionAndShowsAllowCameraFallbackWhenDenied() {
    val vm = launchApp()

    composeTestRule.onNodeWithTag("nav_exchange").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("kx_scan_reply_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // Verify denied permission state shows explicit Allow camera action and clicking it triggers request flow
    vm.openQrScanner(com.daniyal.alienencryption.ui.QrTarget.REPLY_IN, permissionDenied = true)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("qr_grant_camera_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()

    // Re-open denied dialog and verify Choose image + Close still work cleanly
    vm.openQrScanner(com.daniyal.alienencryption.ui.QrTarget.REPLY_IN, permissionDenied = true)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("qr_choose_image_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("qr_scan_close_button").performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun vaultPasswordVisibilityToggleAndChangePasswordForBothVaults() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    MediaVaultEngine.wipeEntireVault(context)

    val vm = launchApp()

    // 1. Password Vault: create with show/hide toggles, add entry, change password, lock & verify
    composeTestRule.onNodeWithTag("nav_keys").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tab_aes").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("vault_add_entry_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("vault_pw_toggle_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("vault_pw1_toggle_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("vault_pw2_toggle_button").assertDoesNotExist()
    org.junit.Assert.assertTrue(
      composeTestRule.onNodeWithTag("vault_pw1_input").fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.Password),
    )
    org.junit.Assert.assertTrue(
      composeTestRule.onNodeWithTag("vault_pw2_input").fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.Password),
    )
    composeTestRule.onNodeWithTag("vault_pw_toggle_button").performClick()
    org.junit.Assert.assertFalse(
      composeTestRule.onNodeWithTag("vault_pw1_input").fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.Password),
    )
    org.junit.Assert.assertFalse(
      composeTestRule.onNodeWithTag("vault_pw2_input").fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.Password),
    )
    composeTestRule.onNodeWithTag("vault_pw1_input").performTextInput("oldpwvault1")
    composeTestRule.onNodeWithTag("vault_pw2_input").performTextInput("oldpwvault1")
    composeTestRule.onNodeWithTag("vault_continue_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("vault_entry_label_input")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("vault_entry_label_input").performTextInput("Vault Key 1")
    composeTestRule.onNodeWithTag("vault_entry_secret_toggle_button").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("vault_entry_secret_input").performTextInput("secret-alpha-1")
    composeTestRule.onNodeWithTag("vault_entry_save_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("vault_entry_card_0")).fetchSemanticsNodes().isNotEmpty()
    }

    // Change Password Vault password
    composeTestRule.onNodeWithTag("pw_vault_change_pw_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("vault_pw_toggle_button").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("vault_pw2_toggle_button").assertDoesNotExist()
    org.junit.Assert.assertFalse(
      composeTestRule.onNodeWithTag("vault_pw1_input").fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.Password),
    )
    org.junit.Assert.assertFalse(
      composeTestRule.onNodeWithTag("vault_pw2_input").fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.Password),
    )
    composeTestRule.onNodeWithTag("vault_pw1_input").performTextInput("newpwvault2")
    composeTestRule.onNodeWithTag("vault_pw2_input").performTextInput("newpwvault2")
    composeTestRule.onNodeWithTag("vault_continue_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("Password vault password updated")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
        .onAllNodes(androidx.compose.ui.test.hasTestTag("vault_lock_button") and androidx.compose.ui.test.isEnabled())
        .fetchSemanticsNodes()
        .isNotEmpty()
    }
    composeTestRule.waitForIdle()

    // Lock and verify old password fails while new password unlocks and keeps entry
    composeTestRule.onNodeWithTag("vault_lock_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("master_use_button")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("master_use_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("vault_pw_toggle_button").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("vault_pw1_input").performTextInput("oldpwvault1")
    composeTestRule.onNodeWithTag("vault_continue_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("Wrong vault password.")).fetchSemanticsNodes().isNotEmpty()
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
        .onAllNodes(androidx.compose.ui.test.hasTestTag("master_use_button") and androidx.compose.ui.test.isEnabled())
        .fetchSemanticsNodes()
        .isNotEmpty()
    }
    composeTestRule.onNodeWithTag("master_use_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("vault_pw1_input").performTextInput("newpwvault2")
    composeTestRule.onNodeWithTag("vault_continue_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("vault_entry_card_0")).fetchSemanticsNodes().isNotEmpty()
    }

    // 2. Media Vault: create with show/hide toggles, change password, lock & verify
    composeTestRule.onNodeWithTag("nav_vault").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("media_vault_create_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("vault_pw_toggle_button").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("vault_pw2_toggle_button").assertDoesNotExist()
    org.junit.Assert.assertFalse(
      composeTestRule.onNodeWithTag("vault_pw1_input").fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.Password),
    )
    org.junit.Assert.assertFalse(
      composeTestRule.onNodeWithTag("vault_pw2_input").fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.Password),
    )
    composeTestRule.onNodeWithTag("vault_pw1_input").performTextInput("oldmedia123")
    composeTestRule.onNodeWithTag("vault_pw2_input").performTextInput("oldmedia123")
    composeTestRule.onNodeWithTag("vault_continue_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("media_vault_change_pw_button")).fetchSemanticsNodes().isNotEmpty()
    }

    composeTestRule.onNodeWithTag("media_vault_change_pw_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("vault_pw_toggle_button").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("vault_pw2_toggle_button").assertDoesNotExist()
    org.junit.Assert.assertFalse(
      composeTestRule.onNodeWithTag("vault_pw1_input").fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.Password),
    )
    org.junit.Assert.assertFalse(
      composeTestRule.onNodeWithTag("vault_pw2_input").fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsProperties.Password),
    )
    composeTestRule.onNodeWithTag("vault_pw1_input").performTextInput("newmedia456")
    composeTestRule.onNodeWithTag("vault_pw2_input").performTextInput("newmedia456")
    composeTestRule.onNodeWithTag("vault_continue_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasText("Media vault password updated")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
        .onAllNodes(androidx.compose.ui.test.hasTestTag("media_vault_lock_button") and androidx.compose.ui.test.isEnabled())
        .fetchSemanticsNodes()
        .isNotEmpty()
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("media_vault_lock_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("media_vault_unlock_button")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("media_vault_unlock_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("vault_pw_toggle_button").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("vault_pw1_input").performTextInput("newmedia456")
    composeTestRule.onNodeWithTag("vault_continue_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodes(androidx.compose.ui.test.hasTestTag("media_vault_add_button")).fetchSemanticsNodes().isNotEmpty()
    }

    MediaVaultEngine.wipeEntireVault(context)
  }
}
