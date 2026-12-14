package com.daniyal.alienencryption

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.daniyal.alienencryption.crypto.EncryptionMode
import com.daniyal.alienencryption.crypto.MediaVaultEngine
import com.daniyal.alienencryption.data.AlienPreferences
import com.daniyal.alienencryption.i18n.AppLang
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainActivityPickerPermissionTest {

  @get:Rule val composeTestRule = createEmptyComposeRule()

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

  @Test
  fun mainActivityLaunchesNativePickersAndCameraPermissionWithHighRequestCodes() {
    ActivityScenario.launch(MainActivity::class.java).use { scenario ->
      var mainActivity: MainActivity? = null
      scenario.onActivity { mainActivity = it }
      val activity = requireNotNull(mainActivity)
      val shadowActivity = Shadows.shadowOf(activity)
      Shadows.shadowOf(activity.application).denyPermissions(Manifest.permission.CAMERA)

      composeTestRule.waitUntil(timeoutMillis = 10_000) {
        composeTestRule.onAllNodes(hasTestTag("nav_files")).fetchSemanticsNodes().isNotEmpty()
      }

      // 1. Native file picker inside MainActivity (FragmentActivity) must dispatch without 16-bit requestCode error
      composeTestRule.onNodeWithTag("nav_files").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("fz_add_files_button").performScrollTo().performClick()
      composeTestRule.waitForIdle()

      val fileIntentForResult = shadowActivity.nextStartedActivityForResult
      assertNotNull("Expected native file picker intent from MainActivity", fileIntentForResult)
      assertEquals(Intent.ACTION_OPEN_DOCUMENT, fileIntentForResult.intent.action)
      assertTrue(
        "ActivityResultRegistry requestCode >= 0x10000 must be accepted by FragmentActivity",
        fileIntentForResult.requestCode >= 0x00010000,
      )
      composeTestRule.onNodeWithText("No system file picker found").assertDoesNotExist()

      // 2. Native folder picker inside MainActivity (FragmentActivity)
      composeTestRule.onNodeWithTag("fz_add_folder_button").performScrollTo().performClick()
      composeTestRule.waitForIdle()

      val folderIntentForResult = shadowActivity.nextStartedActivityForResult
      assertNotNull("Expected native folder picker intent from MainActivity", folderIntentForResult)
      assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, folderIntentForResult.intent.action)
      assertTrue(folderIntentForResult.requestCode >= 0x00010000)
      composeTestRule.onNodeWithText("No system file picker found").assertDoesNotExist()

      // 3. Camera permission request inside MainActivity (FragmentActivity)
      composeTestRule.onNodeWithTag("nav_exchange").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("kx_scan_reply_button").performScrollTo().performClick()
      composeTestRule.waitForIdle()

      val permRequest = shadowActivity.lastRequestedPermission
      val permissionIntentForResult = shadowActivity.nextStartedActivityForResult
      assertTrue(
        "Expected runtime permission request from MainActivity",
        permRequest != null || permissionIntentForResult != null,
      )
      val requestedPerms =
        permRequest?.requestedPermissions
          ?: permissionIntentForResult?.intent?.getStringArrayExtra(
            "androidx.activity.result.contract.extra.PERMISSIONS",
          )
          ?: permissionIntentForResult?.intent?.getStringArrayExtra(
            "android.content.pm.extra.REQUEST_PERMISSIONS_NAMES",
          )
      assertTrue(requestedPerms?.contains(Manifest.permission.CAMERA) == true)
      val permRequestCode = permRequest?.requestCode ?: permissionIntentForResult.requestCode
      assertTrue(
        "ActivityResultRegistry permission requestCode >= 0x10000 must be accepted by FragmentActivity",
        permRequestCode >= 0x00010000,
      )
      assertEquals(
        PackageManager.PERMISSION_DENIED,
        activity.checkSelfPermission(Manifest.permission.CAMERA),
      )

      // 4. Simulate denied permission callback -> Allow camera button in QrScanDialog also dispatches cleanly
      scenario.onActivity { act ->
        act.onRequestPermissionsResult(
          permRequestCode,
          arrayOf(Manifest.permission.CAMERA),
          intArrayOf(PackageManager.PERMISSION_DENIED),
        )
      }
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("qr_grant_camera_button").performClick()
      composeTestRule.waitForIdle()
      val secondPermOrSettings =
        shadowActivity.lastRequestedPermission != null ||
          shadowActivity.nextStartedActivityForResult != null ||
          shadowActivity.nextStartedActivity != null
      assertTrue("Expected Allow camera button to re-request permission or open settings", secondPermOrSettings)
    }
  }
}
