package com.daniyal.alienencryption.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore
import android.util.Size
import android.view.MotionEvent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.daniyal.alienencryption.crypto.EncryptionMode
import com.daniyal.alienencryption.i18n.AlienStrings
import com.daniyal.alienencryption.i18n.AppLang
import com.daniyal.alienencryption.ui.ActiveDialog
import com.daniyal.alienencryption.ui.AlienUiState
import com.daniyal.alienencryption.ui.InAppPickerTarget
import com.daniyal.alienencryption.ui.MainViewModel
import com.daniyal.alienencryption.ui.MobileTab
import com.daniyal.alienencryption.ui.QrTarget
import com.daniyal.alienencryption.ui.VaultPromptPurpose
import com.daniyal.alienencryption.ui.theme.JetBrainsMonoFontFamily
import com.daniyal.alienencryption.ui.theme.LocalAlienColors
import com.daniyal.alienencryption.ui.theme.VazirmatnFontFamily
import com.daniyal.alienencryption.utils.QrUtils
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickKeyBottomSheet(
  state: AlienUiState,
  vm: MainViewModel,
) {
  if (!state.quickKeySheetOpen) return
  val c = LocalAlienColors.current
  val s = state.strings
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val selectedMode = if (state.mode == EncryptionMode.RSA) EncryptionMode.RSA else EncryptionMode.AES

  ModalBottomSheet(
    onDismissRequest = { vm.setQuickKeySheetOpen(false) },
    sheetState = sheetState,
    containerColor = c.sf,
    contentColor = c.tx,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .navigationBarsPadding()
          .imePadding()
          .padding(horizontal = 18.dp)
          .padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = s.quickKeyTitle,
        color = c.tx,
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
      )

      AlienSegmentedTabs(
        items =
          listOf(
            SegTabItem(EncryptionMode.AES, s.tabPass, "AES-256", "sheet_tab_aes"),
            SegTabItem(EncryptionMode.RSA, s.tabKeyPair, "RSA-2048", "sheet_tab_rsa"),
          ),
        selectedId = selectedMode,
        onSelect = vm::setMode,
        compactStack = true,
        modifier = Modifier.fillMaxWidth(),
      )

      if (selectedMode == EncryptionMode.AES) {
        AlienField(
          value = state.keyInput,
          onValueChange = vm::onKeyInputChange,
          placeholder = s.keyPlaceholder,
          singleLine = true,
          masked = !state.keyVisible,
          fontFamily = JetBrainsMonoFontFamily,
          tag = "sheet_secret_key_input",
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          AlienButton(
            text = if (state.keyVisible) s.hide else s.show,
            onClick = vm::toggleKeyVisible,
            compact = true,
            modifier = Modifier.weight(1f),
          )
          AlienButton(
            text = s.paste,
            onClick = vm::pasteKey,
            compact = true,
            modifier = Modifier.weight(1f),
          )
          AlienButton(
            text = s.randomKey,
            onClick = vm::generateRandomKey,
            compact = true,
            modifier = Modifier.weight(1f),
          )
        }
        if (state.vaultCipher != null) {
          if (state.pwVaultBioEnabled) {
            AlienButton(
              text = s.bioUnlockBtn,
              onClick = {
                vm.setQuickKeySheetOpen(false)
                vm.unlockPasswordVaultWithBiometric(autoFillFirst = true)
              },
              primary = true,
              compact = true,
              modifier = Modifier.fillMaxWidth(),
              tag = "sheet_bio_unlock_button",
            )
          }
          AlienButton(
            text = s.masterUseBtn,
            onClick = {
              vm.setQuickKeySheetOpen(false)
              vm.onUseMasterClick(autoFillFirst = true)
            },
            primary = !state.pwVaultBioEnabled,
            compact = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(s.publicKeyLabel, color = c.tx, fontFamily = VazirmatnFontFamily, fontSize = 14.sp)
          KeyStatusPill(state.pubStatus, s.pillNotSet, s.pillInvalid, s.pillReadyEnc)
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(s.privateKeyLabel, color = c.tx, fontFamily = VazirmatnFontFamily, fontSize = 14.sp)
          KeyStatusPill(state.privStatus, s.pillNotSet, s.pillInvalid, s.pillReadyDec)
        }
        AlienButton(
          text = s.genRsaBtn,
          onClick = vm::generateRsaKeys,
          primary = true,
          compact = true,
          enabled = !state.busy,
          modifier = Modifier.fillMaxWidth(),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AlienButton(
          text = s.openFullKeys,
          onClick = {
            vm.setQuickKeySheetOpen(false)
            vm.selectMobileTab(MobileTab.KEYS)
          },
          compact = true,
          modifier = Modifier.weight(1f),
        )
        AlienButton(
          text = s.closeBtn,
          onClick = { vm.setQuickKeySheetOpen(false) },
          primary = true,
          compact = true,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@Composable
fun AlienDialogsHost(
  dialog: ActiveDialog,
  strings: AlienStrings,
  lang: AppLang,
  vm: MainViewModel,
  onRequestCameraPermission: (QrTarget) -> Unit = {},
) {
  when (dialog) {
    ActiveDialog.None -> Unit
    is ActiveDialog.QrShow ->
      QrShowDialog(
        dialog = dialog,
        strings = strings,
        onCopyImage = { vm.copyQrImage(dialog.bitmap) },
        onClose = vm::dismissDialog,
      )
    is ActiveDialog.QrScan -> QrScanDialog(dialog, strings, vm, onRequestCameraPermission)
    is ActiveDialog.VaultPrompt -> VaultPasswordDialog(dialog, strings, vm)
    is ActiveDialog.AddVaultEntry ->
      AddVaultEntryDialog(
        dialog = dialog,
        strings = strings,
        onSave = vm::saveNewVaultEntry,
        onDismiss = vm::dismissDialog,
      )
    is ActiveDialog.MediaVaultViewer ->
      MediaVaultViewerDialog(
        dialog = dialog,
        strings = strings,
        onExport = { vm.exportMediaVaultItem(dialog.entry) },
        onDelete = {
          vm.dismissDialog()
          vm.askDeleteMediaVaultItem(dialog.entry)
        },
        onClose = vm::dismissDialog,
      )
    is ActiveDialog.ConfirmRemoveOriginals ->
      ConfirmRemoveOriginalsDialog(
        dialog = dialog,
        strings = strings,
        lang = lang,
        onKeep = vm::dismissDialog,
        onRemoveOriginals = { vm.confirmRemoveOriginals(dialog.uris) },
      )
    is ActiveDialog.Confirm -> ConfirmActionDialog(dialog, strings, vm::dismissDialog)
    is ActiveDialog.InAppFileBrowser ->
      InAppFileBrowserDialog(
        target = dialog.target,
        strings = strings,
        lang = lang,
        onConfirm = { uris -> vm.onInAppPickerResult(dialog.target, uris) },
        onDismiss = vm::dismissDialog,
      )
  }
}

@Composable
private fun QrShowDialog(
  dialog: ActiveDialog.QrShow,
  strings: AlienStrings,
  onCopyImage: () -> Unit,
  onClose: () -> Unit,
) {
  val c = LocalAlienColors.current
  Dialog(
    onDismissRequest = onClose,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = c.sf,
      border = BorderStroke(1.dp, c.ln),
      modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 440.dp),
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(18.dp),
      ) {
        Box(
          modifier =
            Modifier
              .fillMaxWidth()
              .aspectRatio(1f)
              .clip(RoundedCornerShape(12.dp))
              .background(Color.White)
              .padding(6.dp),
        ) {
          Image(
            bitmap = dialog.bitmap.asImageBitmap(),
            contentDescription = "QR code",
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.None,
            modifier = Modifier.fillMaxSize(),
          )
        }
        Spacer(Modifier.height(10.dp))
        Text(
          text = strings.qrFriendHint,
          color = c.mu,
          fontFamily = VazirmatnFontFamily,
          fontSize = 13.sp,
          textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          AlienButton(
            text = strings.copyQrImage,
            onClick = onCopyImage,
            compact = true,
            modifier = Modifier.weight(1.25f),
            tag = "copy_qr_image_button",
          )
          AlienButton(
            text = strings.closeBtn,
            onClick = onClose,
            primary = true,
            compact = true,
            modifier = Modifier.weight(1f),
            tag = "qr_show_close_button",
          )
        }
      }
    }
  }
}

@Composable
private fun QrScanDialog(
  dialog: ActiveDialog.QrScan,
  strings: AlienStrings,
  vm: MainViewModel,
  onRequestCameraPermission: (QrTarget) -> Unit,
) {
  val c = LocalAlienColors.current
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  var hasCameraPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED,
    )
  }
  var hasFlashUnit by remember { mutableStateOf(false) }
  var torchEnabled by remember { mutableStateOf(false) }
  var boundCamera by remember { mutableStateOf<Camera?>(null) }

  DisposableEffect(lifecycleOwner, context) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        val grantedNow =
          ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (grantedNow && !hasCameraPermission) {
          hasCameraPermission = true
          vm.setQrScanCameraActive()
        } else if (!grantedNow && hasCameraPermission) {
          hasCameraPermission = false
        }
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val pickVisualMediaContract = remember { ActivityResultContracts.PickVisualMedia() }
  val openDocContract = remember { ActivityResultContracts.OpenDocument() }
  val getContentContract = remember { ActivityResultContracts.GetContent() }
  val startForResultContract = remember { ActivityResultContracts.StartActivityForResult() }

  val imagePicker =
    rememberLauncherForActivityResult(pickVisualMediaContract) { uri ->
      if (uri != null) vm.decodeQrFromImageUri(uri)
    }

  val imageDocFallback =
    rememberLauncherForActivityResult(openDocContract) { uri ->
      if (uri != null) vm.decodeQrFromImageUri(uri)
    }

  val imageGetFallback =
    rememberLauncherForActivityResult(getContentContract) { uri ->
      if (uri != null) vm.decodeQrFromImageUri(uri)
    }

  val imagePickFallback =
    rememberLauncherForActivityResult(startForResultContract) { res ->
      if (res.resultCode == Activity.RESULT_OK) {
        val uri = res.data?.data ?: res.data?.clipData?.let { if (it.itemCount > 0) it.getItemAt(0).uri else null }
        if (uri != null) vm.decodeQrFromImageUri(uri)
      }
    }

  Dialog(
    onDismissRequest = vm::dismissDialog,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = c.sf,
      border = BorderStroke(1.dp, c.ln),
      modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 460.dp),
    ) {
      Column(modifier = Modifier.padding(16.dp)) {
        if (hasCameraPermission) {
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(c.fd),
          ) {
            CameraQrPreview(
              lifecycleOwner = lifecycleOwner,
              onCameraBound = { cam ->
                boundCamera = cam
                hasFlashUnit = cam.cameraInfo.hasFlashUnit()
              },
              onQrDetected = vm::onQrDecoded,
              onCameraError = vm::setQrScanCameraUnavailable,
              modifier = Modifier.fillMaxSize(),
            )
          }
          Spacer(Modifier.height(8.dp))
        }
        Text(
          text =
            if (hasCameraPermission && dialog.message == strings.qrPoint) {
              "${dialog.message} ${strings.qrTapFocusHint}"
            } else {
              dialog.message
            },
          color = c.mu,
          fontFamily = VazirmatnFontFamily,
          fontSize = 13.sp,
          lineHeight = 18.sp,
        )
        Spacer(Modifier.height(10.dp))
        if (!hasCameraPermission) {
          AlienButton(
            text = strings.qrAllowCameraBtn,
            onClick = { onRequestCameraPermission(dialog.target) },
            primary = true,
            compact = true,
            modifier = Modifier.fillMaxWidth(),
            tag = "qr_grant_camera_button",
          )
          Spacer(Modifier.height(8.dp))
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          AlienButton(
            text = strings.chooseImage,
            onClick = {
              val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
              val launched =
                runCatching { imagePicker.launch(request) }.isSuccess ||
                  runCatching { imageDocFallback.launch(arrayOf("image/*")) }.isSuccess ||
                  runCatching { imageGetFallback.launch("image/*") }.isSuccess ||
                  runCatching {
                    imagePickFallback.launch(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"))
                  }.isSuccess ||
                  runCatching {
                    imagePickFallback.launch(Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI))
                  }.isSuccess
              if (!launched) vm.promptNoFilePicker(InAppPickerTarget.QR_IMAGE)
            },
            compact = true,
            modifier = Modifier.weight(1f),
            tag = "qr_choose_image_button",
          )
          if (hasCameraPermission && hasFlashUnit) {
            AlienButton(
              text = if (torchEnabled) strings.qrTorchOff else strings.qrTorchOn,
              onClick = {
                val next = !torchEnabled
                torchEnabled = next
                boundCamera?.cameraControl?.enableTorch(next)
              },
              compact = true,
              modifier = Modifier.weight(1f),
              tag = "qr_torch_button",
            )
          }
          AlienButton(
            text = strings.closeBtn,
            onClick = vm::dismissDialog,
            primary = hasCameraPermission,
            compact = true,
            modifier = Modifier.weight(1f),
            tag = "qr_scan_close_button",
          )
        }
      }
    }
  }
}

@SuppressLint("ClickableViewAccessibility")
@Composable
private fun CameraQrPreview(
  lifecycleOwner: androidx.lifecycle.LifecycleOwner,
  onCameraBound: (Camera) -> Unit,
  onQrDetected: (String) -> Unit,
  onCameraError: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val executor = remember { Executors.newSingleThreadExecutor() }
  val delivered = remember { AtomicBoolean(false) }
  var disposed by remember { mutableStateOf(false) }
  var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }

  DisposableEffect(Unit) {
    onDispose {
      disposed = true
      cameraProviderRef?.unbindAll()
      executor.shutdown()
    }
  }

  AndroidView(
    modifier = modifier,
    factory = { ctx ->
      val previewView =
        PreviewView(ctx).apply {
          implementationMode = PreviewView.ImplementationMode.COMPATIBLE
          scaleType = PreviewView.ScaleType.FILL_CENTER
        }
      val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
      cameraProviderFuture.addListener(
        {
          if (disposed) return@addListener
          try {
            val provider = cameraProviderFuture.get()
            cameraProviderRef = provider
            val selector =
              when {
                provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                else -> {
                  onCameraError()
                  return@addListener
                }
              }

            val resSelector =
              ResolutionSelector.Builder()
                .setResolutionStrategy(
                  ResolutionStrategy(
                    Size(1920, 1080),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                  ),
                )
                .build()

            val preview =
              Preview.Builder()
                .setResolutionSelector(resSelector)
                .build()
                .also { it.surfaceProvider = previewView.surfaceProvider }

            val analysis =
              ImageAnalysis.Builder()
                .setResolutionSelector(resSelector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { analyzer ->
                  analyzer.setAnalyzer(executor) { imageProxy ->
                    try {
                      if (!delivered.get() && !disposed) {
                        val yPlane = imageProxy.planes.firstOrNull()
                        if (yPlane != null) {
                          val yBytes = extractYPlane(yPlane, imageProxy.width, imageProxy.height)
                          val decoded =
                            QrUtils.decodeFromYuv(
                              yBytes,
                              imageProxy.width,
                              imageProxy.height,
                              imageProxy.imageInfo.rotationDegrees,
                            )
                          if (decoded != null && delivered.compareAndSet(false, true)) {
                            ContextCompat.getMainExecutor(context).execute {
                              if (!disposed) onQrDetected(decoded)
                            }
                          }
                        }
                      }
                    } finally {
                      imageProxy.close()
                    }
                  }
                }

            provider.unbindAll()
            val camera = provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
            onCameraBound(camera)

            previewView.post {
              if (!disposed && previewView.width > 0 && previewView.height > 0) {
                val pt =
                  previewView.meteringPointFactory.createPoint(
                    previewView.width / 2f,
                    previewView.height / 2f,
                  )
                camera.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(pt).build())
              }
            }

            previewView.setOnTouchListener { _, event ->
              if (event.action == MotionEvent.ACTION_UP) {
                val pt = previewView.meteringPointFactory.createPoint(event.x, event.y)
                camera.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(pt).build())
              }
              true
            }
          } catch (_: Exception) {
            if (!disposed) onCameraError()
          }
        },
        ContextCompat.getMainExecutor(ctx),
      )
      previewView
    },
  )
}

private fun extractYPlane(
  yPlane: androidx.camera.core.ImageProxy.PlaneProxy,
  width: Int,
  height: Int,
): ByteArray {
  val buf = yPlane.buffer
  buf.rewind()
  val rowStride = yPlane.rowStride
  val pixelStride = yPlane.pixelStride
  val yBytes = ByteArray(width * height)

  if (pixelStride == 1 && rowStride == width && buf.remaining() >= yBytes.size) {
    buf.get(yBytes)
    return yBytes
  }

  if (pixelStride == 1) {
    for (row in 0 until height) {
      val rowStart = row * rowStride
      if (rowStart >= buf.limit()) break
      buf.position(rowStart)
      val toCopy = minOf(width, buf.remaining())
      buf.get(yBytes, row * width, toCopy)
    }
    return yBytes
  }

  for (row in 0 until height) {
    val rowStart = row * rowStride
    for (col in 0 until width) {
      val idx = rowStart + col * pixelStride
      if (idx < buf.limit()) {
        yBytes[row * width + col] = buf.get(idx)
      }
    }
  }
  return yBytes
}

@Composable
private fun VaultPasswordDialog(
  dialog: ActiveDialog.VaultPrompt,
  strings: AlienStrings,
  vm: MainViewModel,
) {
  val c = LocalAlienColors.current
  var pw1 by remember(dialog.title, dialog.isCreate, dialog.purpose) { mutableStateOf("") }
  var pw2 by remember(dialog.title, dialog.isCreate, dialog.purpose) { mutableStateOf("") }
  var revealPasswords by remember(dialog.title, dialog.isCreate, dialog.purpose) { mutableStateOf(false) }

  Dialog(onDismissRequest = vm::dismissDialog) {
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = c.sf,
      border = BorderStroke(1.dp, c.ln),
      modifier = Modifier.widthIn(max = 380.dp),
    ) {
      Column(modifier = Modifier.padding(18.dp)) {
        Text(
          text = dialog.title,
          color = c.tx,
          fontFamily = VazirmatnFontFamily,
          fontWeight = FontWeight.Bold,
          fontSize = 16.sp,
        )
        Spacer(Modifier.height(6.dp))
        Text(
          text = dialog.subtitle.ifEmpty { strings.vaultHint },
          color = c.mu,
          fontFamily = VazirmatnFontFamily,
          fontSize = 13.sp,
          lineHeight = 18.sp,
        )
        Spacer(Modifier.height(10.dp))
        AlienField(
          value = pw1,
          onValueChange = { pw1 = it },
          placeholder = strings.vaultPh,
          singleLine = true,
          masked = !revealPasswords,
          fontFamily = JetBrainsMonoFontFamily,
          keyboardOptions = KeyboardOptions(imeAction = if (dialog.isCreate) ImeAction.Next else ImeAction.Done),
          keyboardActions = KeyboardActions(onDone = { vm.submitVaultPassword(pw1, pw2) }),
          tag = "vault_pw1_input",
        )
        if (dialog.isCreate) {
          Spacer(Modifier.height(8.dp))
          AlienField(
            value = pw2,
            onValueChange = { pw2 = it },
            placeholder = strings.vaultPh2,
            singleLine = true,
            masked = !revealPasswords,
            fontFamily = JetBrainsMonoFontFamily,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { vm.submitVaultPassword(pw1, pw2) }),
            tag = "vault_pw2_input",
          )
        }
        Spacer(Modifier.height(4.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
        ) {
          TextButton(
            onClick = { revealPasswords = !revealPasswords },
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            colors =
              ButtonDefaults.textButtonColors(
                contentColor = c.ac,
              ),
            modifier =
              Modifier
                .minimumInteractiveComponentSize()
                .testTag("vault_pw_toggle_button"),
          ) {
            Icon(
              imageVector = if (revealPasswords) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
              text = if (revealPasswords) strings.hide else strings.show,
              fontFamily = VazirmatnFontFamily,
              fontWeight = FontWeight.SemiBold,
              fontSize = 13.sp,
            )
          }
        }
        if (dialog.error.isNotEmpty()) {
          Spacer(Modifier.height(8.dp))
          Text(
            text = dialog.error,
            color = c.er,
            fontFamily = VazirmatnFontFamily,
            fontSize = 13.sp,
          )
        }
        Spacer(Modifier.height(12.dp))
        if (!dialog.isCreate && dialog.showBiometricOption) {
          AlienButton(
            text = strings.bioUnlockBtn,
            onClick = {
              if (dialog.purpose == VaultPromptPurpose.PW_VAULT_UNLOCK ||
                dialog.purpose == VaultPromptPurpose.PW_VAULT_UNLOCK_FOR_RSA_SAVE
              ) {
                vm.unlockPasswordVaultWithBiometric()
              } else {
                vm.unlockMediaVaultWithBiometric()
              }
            },
            compact = true,
            modifier = Modifier.fillMaxWidth(),
            tag = "vault_dialog_bio_button",
          )
          Spacer(Modifier.height(8.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          AlienButton(
            text = dialog.confirmLabel.ifEmpty { strings.continueBtn },
            onClick = { vm.submitVaultPassword(pw1, pw2) },
            primary = true,
            compact = true,
            modifier = Modifier.weight(1f),
            tag = "vault_continue_button",
          )
          AlienButton(
            text = strings.cancelBtn,
            onClick = vm::dismissDialog,
            compact = true,
            modifier = Modifier.weight(1f),
            tag = "vault_cancel_button",
          )
        }
      }
    }
  }
}

@Composable
private fun ConfirmActionDialog(
  dialog: ActiveDialog.Confirm,
  strings: AlienStrings,
  onDismiss: () -> Unit,
) {
  val c = LocalAlienColors.current
  Dialog(onDismissRequest = onDismiss) {
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = c.sf,
      border = BorderStroke(1.dp, c.ln),
      modifier = Modifier.widthIn(max = 380.dp),
    ) {
      Column(modifier = Modifier.padding(18.dp)) {
        Text(
          text = dialog.title,
          color = c.tx,
          fontFamily = VazirmatnFontFamily,
          fontWeight = FontWeight.Bold,
          fontSize = 16.sp,
        )
        Spacer(Modifier.height(6.dp))
        Text(
          text = dialog.body,
          color = c.mu,
          fontFamily = VazirmatnFontFamily,
          fontSize = 13.sp,
          lineHeight = 18.sp,
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          AlienButton(
            text = dialog.confirmLabel,
            onClick = dialog.onConfirm,
            primary = true,
            compact = true,
            modifier = Modifier.weight(1f),
            tag = "confirm_ok_button",
          )
          AlienButton(
            text = strings.cancelBtn,
            onClick = onDismiss,
            compact = true,
            modifier = Modifier.weight(1f),
            tag = "confirm_cancel_button",
          )
        }
      }
    }
  }
}
