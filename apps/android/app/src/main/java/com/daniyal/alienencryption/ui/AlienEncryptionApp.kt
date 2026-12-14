package com.daniyal.alienencryption.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.daniyal.alienencryption.i18n.AppLang
import com.daniyal.alienencryption.ui.components.AlienDialogsHost
import com.daniyal.alienencryption.ui.components.AlienFooter
import com.daniyal.alienencryption.ui.components.AlienToastOverlay
import com.daniyal.alienencryption.ui.components.AppLockOverlay
import com.daniyal.alienencryption.ui.components.BusyOverlayWrapper
import com.daniyal.alienencryption.ui.components.QuickKeyBottomSheet
import com.daniyal.alienencryption.ui.screens.FilesSection
import com.daniyal.alienencryption.ui.screens.KeyExchangePanel
import com.daniyal.alienencryption.ui.screens.KeysTabScreen
import com.daniyal.alienencryption.ui.screens.MediaVaultScreen
import com.daniyal.alienencryption.ui.screens.MessageSection
import com.daniyal.alienencryption.ui.theme.AlienEncryptionTheme
import com.daniyal.alienencryption.ui.theme.LocalAlienColors
import com.daniyal.alienencryption.ui.theme.LoraFontFamily
import com.daniyal.alienencryption.ui.theme.VazirmatnFontFamily
import com.daniyal.alienencryption.utils.BiometricHelper
import com.daniyal.alienencryption.utils.findFragmentActivity

private data class NavDest(
  val tab: MobileTab,
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val tag: String,
)

@Composable
fun AlienEncryptionApp(
  vm: MainViewModel = viewModel(),
  onThemeResolved: (Boolean) -> Unit = {},
) {
  val state by vm.uiState.collectAsStateWithLifecycle()
  val systemDark = isSystemInDarkTheme()
  val isDark = state.darkTheme ?: systemDark

  LaunchedEffect(isDark) {
    onThemeResolved(isDark)
  }

  val context = LocalContext.current
  val reducedMotion = remember(context) {
    try {
      Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    } catch (_: Exception) {
      false
    }
  }

  val layoutDir = if (state.lang == AppLang.FA) LayoutDirection.Rtl else LayoutDirection.Ltr

  val openMultiDocsContract = remember { ActivityResultContracts.OpenMultipleDocuments() }
  val openDocContract = remember { ActivityResultContracts.OpenDocument() }
  val getMultiContentsContract = remember { ActivityResultContracts.GetMultipleContents() }
  val getContentContract = remember { ActivityResultContracts.GetContent() }
  val startForResultContract = remember { ActivityResultContracts.StartActivityForResult() }
  val openDocTreeContract = remember { ActivityResultContracts.OpenDocumentTree() }
  val createDocContract = remember { ActivityResultContracts.CreateDocument("*/*") }
  val pickMultiVisualContract = remember { ActivityResultContracts.PickMultipleVisualMedia() }
  val startIntentSenderContract = remember { ActivityResultContracts.StartIntentSenderForResult() }
  val requestPermissionContract = remember { ActivityResultContracts.RequestPermission() }

  val filePicker =
    rememberLauncherForActivityResult(openMultiDocsContract) { uris ->
      vm.addFileUris(uris)
    }

  val filePickerSingleDocFallback =
    rememberLauncherForActivityResult(openDocContract) { uri ->
      if (uri != null) vm.addFileUris(listOf(uri))
    }

  val filePickerMultiFallback =
    rememberLauncherForActivityResult(getMultiContentsContract) { uris ->
      vm.addFileUris(uris)
    }

  val filePickerSingleGetFallback =
    rememberLauncherForActivityResult(getContentContract) { uri ->
      if (uri != null) vm.addFileUris(listOf(uri))
    }

  val filePickerIntentFallback =
    rememberLauncherForActivityResult(startForResultContract) { res ->
      if (res.resultCode == Activity.RESULT_OK) {
        val uris = extractPickedUris(res.data)
        if (uris.isNotEmpty()) vm.addFileUris(uris)
      }
    }

  val folderPicker =
    rememberLauncherForActivityResult(openDocTreeContract) { uri ->
      if (uri != null) vm.addFolderUri(uri)
    }

  val folderPickerIntentFallback =
    rememberLauncherForActivityResult(startForResultContract) { res ->
      if (res.resultCode == Activity.RESULT_OK) {
        res.data?.data?.let { vm.addFolderUri(it) }
      }
    }

  val pemPicker =
    rememberLauncherForActivityResult(openDocContract) { uri ->
      if (uri != null) vm.importPemFromUri(uri)
    }

  val pemPickerGetFallback =
    rememberLauncherForActivityResult(getContentContract) { uri ->
      if (uri != null) vm.importPemFromUri(uri)
    }

  val pemPickerIntentFallback =
    rememberLauncherForActivityResult(startForResultContract) { res ->
      if (res.resultCode == Activity.RESULT_OK) {
        val uri = extractPickedUris(res.data).firstOrNull()
        if (uri != null) vm.importPemFromUri(uri)
      }
    }

  val saveDocumentLauncher =
    rememberLauncherForActivityResult(createDocContract) { uri ->
      vm.completePendingSave(uri)
    }

  val pickVaultMedia =
    rememberLauncherForActivityResult(pickMultiVisualContract) { uris ->
      if (uris.isNotEmpty()) vm.importMediaToVault(uris)
    }

  val pickVaultMediaFiles =
    rememberLauncherForActivityResult(openMultiDocsContract) { uris ->
      if (uris.isNotEmpty()) vm.importMediaToVault(uris)
    }

  val pickVaultMediaMultiFallback =
    rememberLauncherForActivityResult(getMultiContentsContract) { uris ->
      if (uris.isNotEmpty()) vm.importMediaToVault(uris)
    }

  val pickVaultMediaIntentFallback =
    rememberLauncherForActivityResult(startForResultContract) { res ->
      if (res.resultCode == Activity.RESULT_OK) {
        val uris = extractPickedUris(res.data)
        if (uris.isNotEmpty()) vm.importMediaToVault(uris)
      }
    }

  val deleteIntentLauncher =
    rememberLauncherForActivityResult(startIntentSenderContract) { result ->
      vm.onDeleteIntentResult(result.resultCode)
    }

  var pendingQrTarget by remember { mutableStateOf<QrTarget?>(null) }
  var canAskBeforeLaunch by remember { mutableStateOf(false) }
  var openSettingsIfPermanentlyDenied by remember { mutableStateOf(false) }
  var pendingSettingsQrTarget by remember { mutableStateOf<QrTarget?>(null) }
  val lifecycleOwner = LocalLifecycleOwner.current

  DisposableEffect(lifecycleOwner, context) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        val target = pendingSettingsQrTarget
        if (target != null) {
          pendingSettingsQrTarget = null
          val grantedNow =
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
              PackageManager.PERMISSION_GRANTED
          vm.openQrScanner(target, permissionDenied = !grantedNow)
        }
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  fun openAppCameraSettings(target: QrTarget) {
    val activity = context.findFragmentActivity()
    val settingsIntent =
      Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
      ).apply {
        if (activity == null) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    pendingSettingsQrTarget = target
    val opened = runCatching { (activity ?: context).startActivity(settingsIntent) }.isSuccess
    if (!opened) {
      pendingSettingsQrTarget = null
      vm.openQrScanner(target, permissionDenied = true)
    }
  }

  val cameraPermissionLauncher =
    rememberLauncherForActivityResult(requestPermissionContract) { granted ->
      val target = pendingQrTarget ?: return@rememberLauncherForActivityResult
      val checkSettings = openSettingsIfPermanentlyDenied
      val askedWithRationaleBefore = canAskBeforeLaunch
      pendingQrTarget = null
      openSettingsIfPermanentlyDenied = false
      canAskBeforeLaunch = false
      if (granted) {
        vm.openQrScanner(target, permissionDenied = false)
      } else {
        val activity = context.findFragmentActivity()
        val canAskAfter =
          activity != null &&
            ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
        if (checkSettings && !askedWithRationaleBefore && !canAskAfter) {
          openAppCameraSettings(target)
        } else {
          vm.openQrScanner(target, permissionDenied = true)
        }
      }
    }

  fun handleScanQr(target: QrTarget) {
    val granted =
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    if (granted) {
      vm.openQrScanner(target, permissionDenied = false)
    } else {
      val activity = context.findFragmentActivity()
      canAskBeforeLaunch =
        activity != null &&
          ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
      openSettingsIfPermanentlyDenied = false
      pendingQrTarget = target
      val launched = runCatching { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }.isSuccess
      if (!launched) {
        pendingQrTarget = null
        canAskBeforeLaunch = false
        vm.openQrScanner(target, permissionDenied = true)
      }
    }
  }

  fun handleAllowCameraFromDialog(target: QrTarget) {
    vm.dismissDialog()
    val granted =
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    if (granted) {
      vm.openQrScanner(target, permissionDenied = false)
      return
    }
    val activity = context.findFragmentActivity()
    canAskBeforeLaunch =
      activity != null &&
        ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
    openSettingsIfPermanentlyDenied = true
    pendingQrTarget = target
    val launched = runCatching { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }.isSuccess
    if (!launched) {
      pendingQrTarget = null
      openSettingsIfPermanentlyDenied = false
      canAskBeforeLaunch = false
      openAppCameraSettings(target)
    }
  }

  fun tryLaunchNative(vararg attempts: () -> Unit): Pair<Boolean, String?> {
    var unexpectedError: String? = null
    for (attempt in attempts) {
      try {
        attempt()
        return true to null
      } catch (_: ActivityNotFoundException) {
        // Try next native Android picker contract/intent
      } catch (t: Throwable) {
        if (unexpectedError == null) {
          unexpectedError = "${t::class.java.simpleName}: ${t.message ?: ""}".trim()
        }
      }
    }
    return false to unexpectedError
  }

  fun launchChooserIfResolved(launcher: (Intent) -> Unit, intent: Intent) {
    val matches = context.packageManager.queryIntentActivities(intent, 0)
    if (matches.isEmpty()) throw ActivityNotFoundException("No handler for $intent")
    launcher(Intent.createChooser(intent, null))
  }

  fun launchPickFiles() {
    val (launched, err) =
      tryLaunchNative(
        { filePicker.launch(arrayOf("*/*")) },
        { filePickerSingleDocFallback.launch(arrayOf("*/*")) },
        {
          filePickerIntentFallback.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT)
              .addCategory(Intent.CATEGORY_OPENABLE)
              .setType("*/*")
              .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
          )
        },
        {
          filePickerIntentFallback.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT)
              .addCategory(Intent.CATEGORY_OPENABLE)
              .setType("*/*"),
          )
        },
        {
          filePickerIntentFallback.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT)
              .addCategory(Intent.CATEGORY_OPENABLE)
              .setType("*/*")
              .setPackage("com.google.android.documentsui")
              .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
          )
        },
        {
          filePickerIntentFallback.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT)
              .addCategory(Intent.CATEGORY_OPENABLE)
              .setType("*/*")
              .setPackage("com.android.documentsui")
              .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
          )
        },
        { filePickerIntentFallback.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")) },
        { filePickerMultiFallback.launch("*/*") },
        { filePickerSingleGetFallback.launch("*/*") },
        {
          filePickerIntentFallback.launch(
            Intent(Intent.ACTION_GET_CONTENT)
              .addCategory(Intent.CATEGORY_OPENABLE)
              .setType("*/*")
              .setPackage("com.google.android.apps.nbu.files")
              .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
          )
        },
        {
          filePickerIntentFallback.launch(
            Intent(Intent.ACTION_GET_CONTENT)
              .setType("*/*")
              .setPackage("com.google.android.apps.nbu.files"),
          )
        },
        {
          filePickerIntentFallback.launch(
            Intent(Intent.ACTION_GET_CONTENT).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
          )
        },
        { filePickerIntentFallback.launch(Intent(Intent.ACTION_GET_CONTENT).setType("*/*")) },
        {
          filePickerIntentFallback.launch(
            Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("file/*"),
          )
        },
        { filePickerIntentFallback.launch(Intent(Intent.ACTION_GET_CONTENT).setType("file/*")) },
        { filePickerIntentFallback.launch(Intent(Intent.ACTION_PICK).setType("*/*")) },
        {
          filePickerIntentFallback.launch(
            Intent(Intent.ACTION_PICK, MediaStore.Files.getContentUri("external")),
          )
        },
        {
          launchChooserIfResolved(
            { filePickerIntentFallback.launch(it) },
            Intent(Intent.ACTION_GET_CONTENT)
              .addCategory(Intent.CATEGORY_OPENABLE)
              .setType("*/*")
              .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
          )
        },
      )
    if (!launched) vm.promptNoFilePicker(InAppPickerTarget.FILES, err)
  }

  fun launchPickFolder() {
    val (launched, err) =
      tryLaunchNative(
        { folderPicker.launch(null) },
        { folderPickerIntentFallback.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)) },
        {
          folderPickerIntentFallback.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).setPackage("com.google.android.documentsui"),
          )
        },
        {
          folderPickerIntentFallback.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).setPackage("com.android.documentsui"),
          )
        },
      )
    if (!launched) vm.promptNoFilePicker(InAppPickerTarget.FOLDER, err)
  }

  fun launchPickPem() {
    val (launched, err) =
      tryLaunchNative(
        { pemPicker.launch(arrayOf("*/*")) },
        {
          pemPickerIntentFallback.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),
          )
        },
        {
          pemPickerIntentFallback.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT)
              .addCategory(Intent.CATEGORY_OPENABLE)
              .setType("*/*")
              .setPackage("com.google.android.documentsui"),
          )
        },
        {
          pemPickerIntentFallback.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT)
              .addCategory(Intent.CATEGORY_OPENABLE)
              .setType("*/*")
              .setPackage("com.android.documentsui"),
          )
        },
        { pemPickerIntentFallback.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")) },
        { pemPickerGetFallback.launch("*/*") },
        {
          pemPickerIntentFallback.launch(
            Intent(Intent.ACTION_GET_CONTENT)
              .setType("*/*")
              .setPackage("com.google.android.apps.nbu.files"),
          )
        },
        { pemPickerIntentFallback.launch(Intent(Intent.ACTION_GET_CONTENT).setType("*/*")) },
        { pemPickerIntentFallback.launch(Intent(Intent.ACTION_GET_CONTENT).setType("file/*")) },
        { pemPickerIntentFallback.launch(Intent(Intent.ACTION_PICK).setType("*/*")) },
        {
          pemPickerIntentFallback.launch(
            Intent(Intent.ACTION_PICK, MediaStore.Files.getContentUri("external")),
          )
        },
        {
          launchChooserIfResolved(
            { pemPickerIntentFallback.launch(it) },
            Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),
          )
        },
      )
    if (!launched) vm.promptNoFilePicker(InAppPickerTarget.PEM, err)
  }

  fun launchPickVaultMediaFiles() {
    val (launched, err) =
      tryLaunchNative(
        { pickVaultMediaFiles.launch(arrayOf("image/*", "video/*")) },
        {
          pickVaultMediaIntentFallback.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT)
              .addCategory(Intent.CATEGORY_OPENABLE)
              .setType("*/*")
              .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
          )
        },
        {
          pickVaultMediaIntentFallback.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT)
              .addCategory(Intent.CATEGORY_OPENABLE)
              .setType("*/*")
              .setPackage("com.google.android.documentsui")
              .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
          )
        },
        {
          pickVaultMediaIntentFallback.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT)
              .addCategory(Intent.CATEGORY_OPENABLE)
              .setType("*/*")
              .setPackage("com.android.documentsui")
              .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
          )
        },
        { pickVaultMediaIntentFallback.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")) },
        { pickVaultMediaMultiFallback.launch("*/*") },
        {
          pickVaultMediaIntentFallback.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),
          )
        },
        {
          pickVaultMediaIntentFallback.launch(
            Intent(Intent.ACTION_GET_CONTENT)
              .setType("*/*")
              .setPackage("com.google.android.apps.nbu.files")
              .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
          )
        },
        {
          pickVaultMediaIntentFallback.launch(
            Intent(Intent.ACTION_GET_CONTENT).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
          )
        },
        {
          pickVaultMediaIntentFallback.launch(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"))
        },
        {
          pickVaultMediaIntentFallback.launch(
            Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
          )
        },
        {
          pickVaultMediaIntentFallback.launch(
            Intent(Intent.ACTION_PICK, MediaStore.Video.Media.EXTERNAL_CONTENT_URI),
          )
        },
        {
          launchChooserIfResolved(
            { pickVaultMediaIntentFallback.launch(it) },
            Intent(Intent.ACTION_GET_CONTENT)
              .addCategory(Intent.CATEGORY_OPENABLE)
              .setType("*/*")
              .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
          )
        },
      )
    if (!launched) vm.promptNoFilePicker(InAppPickerTarget.VAULT_MEDIA, err)
  }

  fun launchPickVaultVisualMedia() {
    val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
    val launched = runCatching { pickVaultMedia.launch(request) }.isSuccess
    if (!launched) launchPickVaultMediaFiles()
  }

  val pendingSave = state.pendingSave
  LaunchedEffect(pendingSave) {
    if (pendingSave != null) {
      try {
        saveDocumentLauncher.launch(pendingSave.fileName)
      } catch (_: Exception) {
        vm.fallbackSavePendingToDownloads()
      }
    }
  }

  val pendingDeleteIntent = state.pendingDeleteIntent
  LaunchedEffect(pendingDeleteIntent) {
    if (pendingDeleteIntent != null) {
      try {
        deleteIntentLauncher.launch(pendingDeleteIntent)
      } catch (_: Exception) {
        vm.onDeleteIntentFailed()
      }
    }
  }

  val pendingBiometric = state.pendingBiometric
  LaunchedEffect(pendingBiometric?.id) {
    val req = pendingBiometric ?: return@LaunchedEffect
    val activity = context.findFragmentActivity()
    if (activity == null) {
      vm.onBiometricError(req, -1, "")
    } else {
      BiometricHelper.authenticateWithCipher(
        activity = activity,
        title = req.title,
        subtitle = req.subtitle,
        negativeText = req.negativeText,
        cipher = req.cipher,
        onSuccess = { resCipher -> vm.onBiometricSuccess(req, resCipher) },
        onError = { code, msg -> vm.onBiometricError(req, code, msg) },
      )
    }
  }

  when {
    state.appLocked -> BackHandler { (context as? android.app.Activity)?.moveTaskToBack(true) }
    state.dialog != ActiveDialog.None -> BackHandler { vm.dismissDialog() }
    state.quickKeySheetOpen -> BackHandler { vm.setQuickKeySheetOpen(false) }
    state.activeTab != MobileTab.MESSAGE -> BackHandler { vm.selectMobileTab(MobileTab.MESSAGE) }
  }

  CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
    AlienEncryptionTheme(darkTheme = isDark) {
      val c = LocalAlienColors.current
      val s = state.strings

      val navItems = remember(s) {
        listOf(
          NavDest(MobileTab.MESSAGE, s.navMessage, Icons.Rounded.Lock, Icons.Outlined.Lock, "nav_message"),
          NavDest(MobileTab.FILES, s.navFiles, Icons.Rounded.FolderZip, Icons.Outlined.FolderZip, "nav_files"),
          NavDest(MobileTab.KEYS, s.navKeys, Icons.Rounded.Key, Icons.Outlined.Key, "nav_keys"),
          NavDest(MobileTab.VAULT, s.navVault, Icons.Rounded.Shield, Icons.Outlined.Shield, "nav_vault"),
          NavDest(MobileTab.EXCHANGE, s.navExchange, Icons.Rounded.SwapHoriz, Icons.Outlined.SwapHoriz, "nav_exchange"),
        )
      }

      BoxWithConstraints(modifier = Modifier.fillMaxSize().background(c.bg)) {
        val useRail = maxWidth >= 840.dp
        val density = LocalDensity.current
        val imeVisible = WindowInsets.ime.getBottom(density) > 0

        Scaffold(
          containerColor = c.bg,
          contentWindowInsets = WindowInsets(0, 0, 0, 0),
          topBar = {
            MobileTopBar(
              title = s.appTitle,
              subtitle = s.tagline,
              wipeTitle = s.wipeBtn,
              themeLabel = if (isDark) s.themeLight else s.themeDark,
              isDark = isDark,
              langLabel = if (state.lang == AppLang.FA) "EN" else "فا",
              onWipe = vm::askWipe,
              onToggleTheme = { vm.toggleTheme(isDark) },
              onToggleLang = vm::toggleLanguage,
            )
          },
          bottomBar = {
            if (!useRail && !imeVisible) {
              Column {
                HorizontalDivider(color = c.ln, thickness = 1.dp)
                NavigationBar(
                  containerColor = c.sf,
                  contentColor = c.tx,
                  windowInsets = WindowInsets.navigationBars,
                ) {
                  navItems.forEach { dest ->
                    val selected = state.activeTab == dest.tab
                    val iconScale by animateFloatAsState(
                      targetValue = if (selected && !reducedMotion) 1.08f else 1f,
                      animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                      label = "nav_icon_scale",
                    )
                    NavigationBarItem(
                      selected = selected,
                      onClick = { vm.selectMobileTab(dest.tab) },
                      icon = {
                        Icon(
                          imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                          contentDescription = dest.label,
                          modifier = Modifier.scale(iconScale),
                        )
                      },
                      label = {
                        Text(
                          text = dest.label,
                          fontFamily = VazirmatnFontFamily,
                          fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                          fontSize = 12.sp,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      },
                      colors =
                        NavigationBarItemDefaults.colors(
                          selectedIconColor = c.ac,
                          selectedTextColor = c.ac,
                          indicatorColor = c.ac.copy(alpha = 0.16f),
                          unselectedIconColor = c.mu,
                          unselectedTextColor = c.mu,
                        ),
                      modifier = Modifier.testTag(dest.tag),
                    )
                  }
                }
              }
            }
          },
        ) { innerPadding ->
          Box(
            modifier =
              Modifier
                .fillMaxSize()
                .background(c.bg)
                .padding(innerPadding),
          ) {
            Row(modifier = Modifier.fillMaxSize()) {
              if (useRail) {
                NavigationRail(
                  containerColor = c.sf,
                  contentColor = c.tx,
                  modifier = Modifier.fillMaxHeight(),
                ) {
                  Spacer(Modifier.height(12.dp))
                  navItems.forEach { dest ->
                    val selected = state.activeTab == dest.tab
                    val iconScale by animateFloatAsState(
                      targetValue = if (selected && !reducedMotion) 1.08f else 1f,
                      animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                      label = "rail_icon_scale",
                    )
                    NavigationRailItem(
                      selected = selected,
                      onClick = { vm.selectMobileTab(dest.tab) },
                      icon = {
                        Icon(
                          imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                          contentDescription = dest.label,
                          modifier = Modifier.scale(iconScale),
                        )
                      },
                      label = {
                        Text(
                          text = dest.label,
                          fontFamily = VazirmatnFontFamily,
                          fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                          fontSize = 12.sp,
                        )
                      },
                      colors =
                        NavigationRailItemDefaults.colors(
                          selectedIconColor = c.ac,
                          selectedTextColor = c.ac,
                          indicatorColor = c.ac.copy(alpha = 0.16f),
                          unselectedIconColor = c.mu,
                          unselectedTextColor = c.mu,
                        ),
                      modifier = Modifier.testTag(dest.tag),
                    )
                  }
                }
              }

              Box(
                contentAlignment = Alignment.TopCenter,
                modifier =
                  Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .imePadding(),
              ) {
                BusyOverlayWrapper(busy = state.busy) {
                  AnimatedContent(
                    targetState = state.activeTab,
                    transitionSpec = {
                      if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                      } else {
                        val forward = targetState.ordinal >= initialState.ordinal
                        val dirForward = if (layoutDir == LayoutDirection.Rtl) !forward else forward
                        (fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                          slideInHorizontally(tween(190, easing = FastOutSlowInEasing)) { w ->
                            if (dirForward) (w * 0.05f).toInt() else -(w * 0.05f).toInt()
                          }).togetherWith(
                          fadeOut(tween(120, easing = FastOutSlowInEasing)) +
                            slideOutHorizontally(tween(130, easing = FastOutSlowInEasing)) { w ->
                              if (dirForward) -(w * 0.04f).toInt() else (w * 0.04f).toInt()
                            },
                        )
                      }
                    },
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize().widthIn(max = 1040.dp),
                    label = "mobile_tab_content",
                  ) { tab ->
                    val tabScrollState = rememberScrollState()
                    Column(
                      modifier =
                        Modifier
                          .fillMaxSize()
                          .verticalScroll(tabScrollState)
                          .padding(horizontal = 14.dp, vertical = 14.dp),
                    ) {
                      when (tab) {
                        MobileTab.MESSAGE ->
                          MessageSection(
                            state = state,
                            vm = vm,
                            reducedMotion = reducedMotion,
                            onPickFiles = ::launchPickFiles,
                          )
                        MobileTab.FILES ->
                          FilesSection(
                            state = state,
                            vm = vm,
                            onPickFiles = ::launchPickFiles,
                            onPickFolder = ::launchPickFolder,
                          )
                        MobileTab.KEYS ->
                          KeysTabScreen(
                            state = state,
                            vm = vm,
                            onPickPem = ::launchPickPem,
                          )
                        MobileTab.VAULT ->
                          MediaVaultScreen(
                            state = state,
                            vm = vm,
                            onPickVisualMedia = ::launchPickVaultVisualMedia,
                            onPickMediaFiles = ::launchPickVaultMediaFiles,
                          )
                        MobileTab.EXCHANGE -> KeyExchangePanel(state, vm, onScanQr = ::handleScanQr)
                      }
                      AlienFooter()
                      Spacer(Modifier.height(24.dp))
                    }
                  }
                }
              }
            }

            AlienToastOverlay(
              toast = state.toast,
              modifier =
                Modifier
                  .align(Alignment.BottomCenter)
                  .imePadding()
                  .padding(bottom = 14.dp),
            )
          }
        }
        if (state.appLocked) {
          AppLockOverlay(
            strings = s,
            onUnlockClick = vm::requestUnlockAppBiometric,
          )
          Box(
            modifier =
              Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 14.dp),
            contentAlignment = Alignment.BottomCenter,
          ) {
            AlienToastOverlay(toast = state.toast)
          }
        }
      }

      if (!state.appLocked) {
        QuickKeyBottomSheet(state = state, vm = vm)
        AlienDialogsHost(
          dialog = state.dialog,
          strings = s,
          lang = state.lang,
          vm = vm,
          onRequestCameraPermission = ::handleAllowCameraFromDialog,
        )
      }
    }
  }
}

@Composable
private fun MobileTopBar(
  title: String,
  subtitle: String,
  wipeTitle: String,
  themeLabel: String,
  isDark: Boolean,
  langLabel: String,
  onWipe: () -> Unit,
  onToggleTheme: () -> Unit,
  onToggleLang: () -> Unit,
) {
  val c = LocalAlienColors.current
  Surface(
    color = c.bg,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier =
        Modifier
          .windowInsetsPadding(WindowInsets.statusBars)
          .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
          Text(
            text = title,
            color = c.tx,
            fontFamily = LoraFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 21.sp,
            lineHeight = 25.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = subtitle,
            color = c.mu,
            fontFamily = VazirmatnFontFamily,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          IconButton(
            onClick = onWipe,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("top_wipe_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.DeleteSweep,
              contentDescription = wipeTitle,
              tint = c.tx,
              modifier = Modifier.size(21.dp),
            )
          }
          IconButton(
            onClick = onToggleTheme,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("top_theme_button"),
          ) {
            Icon(
              imageVector = if (isDark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
              contentDescription = themeLabel,
              tint = c.ac,
              modifier = Modifier.size(21.dp),
            )
          }
          OutlinedButton(
            onClick = onToggleLang,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, c.ln),
            colors =
              ButtonDefaults.outlinedButtonColors(
                containerColor = c.sf,
                contentColor = c.tx,
              ),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            modifier = Modifier.minimumInteractiveComponentSize().height(36.dp).testTag("top_lang_button"),
          ) {
            Text(
              text = langLabel,
              fontFamily = VazirmatnFontFamily,
              fontWeight = FontWeight.SemiBold,
              fontSize = 13.sp,
            )
          }
        }
      }
      Spacer(Modifier.height(6.dp))
      HorizontalDivider(color = c.ln.copy(alpha = 0.7f), thickness = 1.dp)
    }
  }
}

private fun extractPickedUris(data: Intent?): List<Uri> {
  if (data == null) return emptyList()
  val out = ArrayList<Uri>()
  val clip = data.clipData
  if (clip != null) {
    for (i in 0 until clip.itemCount) {
      clip.getItemAt(i).uri?.let { out.add(it) }
    }
  }
  if (out.isEmpty()) {
    data.data?.let { out.add(it) }
  }
  return out
}
