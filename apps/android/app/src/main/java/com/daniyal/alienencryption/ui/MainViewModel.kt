package com.daniyal.alienencryption.ui

import android.app.Activity
import android.app.Application
import android.app.RecoverableSecurityException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.activity.result.IntentSenderRequest
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.daniyal.alienencryption.crypto.AlienCodec
import com.daniyal.alienencryption.crypto.AlienCrypto
import com.daniyal.alienencryption.crypto.CryptoErrorKey
import com.daniyal.alienencryption.crypto.CryptoException
import com.daniyal.alienencryption.crypto.EncryptionMode
import com.daniyal.alienencryption.crypto.FileCryptoEngine
import com.daniyal.alienencryption.crypto.KxOfferState
import com.daniyal.alienencryption.crypto.MediaVaultEngine
import com.daniyal.alienencryption.crypto.MediaVaultEntry
import com.daniyal.alienencryption.crypto.MediaVaultIndex
import com.daniyal.alienencryption.crypto.PasswordVaultEntry
import com.daniyal.alienencryption.crypto.QueuedFileItem
import com.daniyal.alienencryption.crypto.VaultCrypto
import com.daniyal.alienencryption.crypto.VaultEntryKind
import com.daniyal.alienencryption.data.AlienPreferences
import com.daniyal.alienencryption.i18n.AlienStrings
import com.daniyal.alienencryption.i18n.AppLang
import com.daniyal.alienencryption.i18n.StringsRepo
import com.daniyal.alienencryption.utils.BiometricAvailability
import com.daniyal.alienencryption.utils.BiometricHelper
import com.daniyal.alienencryption.utils.CipherPrepResult
import com.daniyal.alienencryption.utils.FileSaver
import com.daniyal.alienencryption.utils.QrUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.PrivateKey
import java.security.PublicKey
import java.util.UUID
import javax.crypto.Cipher

enum class KeyPillStatus {
  NOT_SET,
  INVALID,
  READY,
}

enum class StatusTone {
  NEUTRAL,
  OK,
  ERROR,
}

enum class KxProtocol {
  HYBRID,
  CLASSIC,
}

enum class MobileTab {
  MESSAGE,
  FILES,
  KEYS,
  VAULT,
  EXCHANGE,
}

enum class QrTarget {
  OFFER_OUT,
  REPLY_IN,
  OFFER_IN,
  REPLY_OUT,
}

enum class VaultPromptPurpose {
  PW_VAULT_CREATE_FROM_KEY,
  PW_VAULT_CREATE_AND_ADD,
  PW_VAULT_CREATE_AND_ADD_RSA,
  PW_VAULT_UNLOCK,
  PW_VAULT_UNLOCK_FOR_RSA_SAVE,
  PW_VAULT_ENABLE_BIO,
  PW_VAULT_CHANGE_PW,
  PW_VAULT_DELETE,
  MEDIA_VAULT_CREATE,
  MEDIA_VAULT_UNLOCK,
  MEDIA_VAULT_ENABLE_BIO,
  MEDIA_VAULT_CHANGE_PW,
  MEDIA_VAULT_DELETE,
}

enum class BiometricPurpose {
  ENABLE_APP_LOCK,
  VERIFY_APP_LOCK,
  ENABLE_PW_VAULT,
  UNLOCK_PW_VAULT,
  ENABLE_MEDIA_VAULT,
  UNLOCK_MEDIA_VAULT,
}

data class PendingBiometricRequest(
  val id: Long,
  val purpose: BiometricPurpose,
  val title: String,
  val subtitle: String,
  val negativeText: String,
  val cipher: Cipher,
)

enum class InAppPickerTarget {
  FILES,
  FOLDER,
  PEM,
  VAULT_MEDIA,
  QR_IMAGE,
}

data class MediaVaultItemUi(
  val entry: MediaVaultEntry,
  val thumbnail: Bitmap?,
  val imageBitmap: ImageBitmap? = thumbnail?.asImageBitmap(),
)

sealed interface ActiveDialog {
  data object None : ActiveDialog
  data class QrShow(val bitmap: Bitmap) : ActiveDialog
  data class QrScan(val target: QrTarget, val message: String) : ActiveDialog
  data class VaultPrompt(
    val isCreate: Boolean,
    val title: String,
    val purpose: VaultPromptPurpose,
    val error: String = "",
    val showBiometricOption: Boolean = false,
    val subtitle: String = "",
    val confirmLabel: String = "",
  ) : ActiveDialog
  data class AddVaultEntry(
    val defaultLabel: String,
    val defaultSecret: String,
    val isRsa: Boolean = false,
    val rsaPubPem: String = "",
    val rsaPrivPem: String = "",
  ) : ActiveDialog
  data class MediaVaultViewer(
    val entry: MediaVaultEntry,
    val imageBitmap: Bitmap? = null,
    val videoFile: File? = null,
  ) : ActiveDialog
  data class ConfirmRemoveOriginals(
    val uris: List<Uri>,
  ) : ActiveDialog
  data class Confirm(
    val title: String,
    val body: String,
    val confirmLabel: String,
    val onConfirm: () -> Unit,
  ) : ActiveDialog
  data class InAppFileBrowser(
    val target: InAppPickerTarget,
  ) : ActiveDialog
}

data class ToastMessage(
  val id: Long,
  val text: String,
  val isError: Boolean,
)

data class PendingSaveRequest(
  val fileName: String,
  val mimeType: String,
  val textContent: String? = null,
  val sourceFile: File? = null,
)

data class AlienUiState(
  val darkTheme: Boolean? = null,
  val lang: AppLang = AppLang.EN,
  val mode: EncryptionMode = EncryptionMode.AES,
  val activeTab: MobileTab = MobileTab.MESSAGE,
  val quickKeySheetOpen: Boolean = false,
  val busy: Boolean = false,
  // Fingerprint unlock (all disabled by default)
  val appLockBioEnabled: Boolean = false,
  val appLocked: Boolean = false,
  val pwVaultBioEnabled: Boolean = false,
  val mediaVaultBioEnabled: Boolean = false,
  // AES & Multi-entry Password Vault
  val keyInput: String = "",
  val keyVisible: Boolean = false,
  val vaultCipher: String? = null,
  val legacyMasterKey: String? = null,
  val vaultUnlocked: Boolean = false,
  val vaultEntries: List<PasswordVaultEntry> = emptyList(),
  // Media Vault
  val mediaVaultExists: Boolean = false,
  val mediaVaultUnlocked: Boolean = false,
  val mediaVaultItems: List<MediaVaultItemUi> = emptyList(),
  // RSA
  val pubPem: String = "",
  val privPem: String = "",
  val privRevealed: Boolean = false,
  val rsaPublicKey: PublicKey? = null,
  val rsaPrivateKey: PrivateKey? = null,
  val pubStatus: KeyPillStatus = KeyPillStatus.NOT_SET,
  val privStatus: KeyPillStatus = KeyPillStatus.NOT_SET,
  val pubFingerprint: String = "",
  // Key Exchange
  val kxProtocol: KxProtocol = KxProtocol.HYBRID,
  val kxOfferOut: String = "",
  val kxReplyIn: String = "",
  val kxOfferIn: String = "",
  val kxReplyOut: String = "",
  val kxCheckCode: String = "",
  val kxResultIsHybrid: Boolean = true,
  val kxSecretReady: Boolean = false,
  // Message
  val messageInput: String = "",
  val resultOutput: String = "",
  val displayedResult: String = "",
  val resultIsCipher: Boolean = false,
  val statusText: String = "",
  val statusTone: StatusTone = StatusTone.NEUTRAL,
  val alienScript: Boolean = true,
  val copyAfterEncrypt: Boolean = false,
  val autoClearIdle: Boolean = false,
  // Files
  val fileQueue: List<QueuedFileItem> = emptyList(),
  val compressFirst: Boolean = false,
  val autoSave: Boolean = false,
  // Dialogs & transient UI
  val dialog: ActiveDialog = ActiveDialog.None,
  val toast: ToastMessage? = null,
  val pendingSave: PendingSaveRequest? = null,
  val pendingDeleteIntent: IntentSenderRequest? = null,
  val pendingBiometric: PendingBiometricRequest? = null,
) {
  val strings get() = StringsRepo.forLang(lang)
  val inputLooksLikeCipher: Boolean get() = AlienCodec.looksLikeCipher(messageInput)
  val filesLookLikeDecrypt: Boolean
    get() = fileQueue.any { it.displayName.endsWith(".enc") || it.displayName.endsWith(".alien") }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
  private val appContext: Context = application.applicationContext
  private val prefs = AlienPreferences(appContext)
  private val syncLockPrefs = appContext.getSharedPreferences("alien_app_lock_sync", Context.MODE_PRIVATE)
  private val workDir = File(appContext.cacheDir, "alien_work").apply { mkdirs() }

  private val _uiState =
    MutableStateFlow(
      AlienUiState(
        appLockBioEnabled = syncLockPrefs.getBoolean("app_lock_bio", false),
        appLocked = syncLockPrefs.getBoolean("app_lock_bio", false),
        mediaVaultExists = MediaVaultEngine.exists(appContext),
      ),
    )
  val uiState: StateFlow<AlienUiState> = _uiState.asStateFlow()

  private var kxOfferState: KxOfferState? = null
  private var kxSharedSecret: ByteArray? = null
  private var pendingLockKey: String? = null
  private var pendingVaultCreateRsa: Pair<String, String>? = null
  private val pendingSaveQueue = ArrayDeque<PendingSaveRequest>()
  private var pwVaultSessionPassword: String? = null
  private var pwVaultAutoFillOnUnlock: Boolean = false
  private var mediaVaultMasterKey: ByteArray? = null
  private var mediaVaultSessionPassword: String? = null
  private var pendingMediaImportUris: List<Uri> = emptyList()
  private var pwVaultBioBlob: String? = null
  private var mediaVaultBioBlob: String? = null
  private var pendingBioSecret: String? = null
  private var initialAppLockPrompted: Boolean = false
  private var currentStatusResolver: ((AlienStrings, AppLang) -> String)? = null
  private var currentToastResolver: ((AlienStrings, AppLang) -> String)? = null

  private var rsaPubDebounceJob: Job? = null
  private var rsaPrivDebounceJob: Job? = null
  private var scrambleJob: Job? = null
  private var idleJob: Job? = null
  private var toastJob: Job? = null

  init {
    viewModelScope.launch {
      prefs.flow.collect { stored ->
        pwVaultBioBlob = stored.pwVaultBioBlob
        mediaVaultBioBlob = stored.mediaVaultBioBlob
        syncLockPrefs.edit().putBoolean("app_lock_bio", stored.appLockBioEnabled).apply()
        val wasFirstStartupCheck = !initialAppLockPrompted
        if (wasFirstStartupCheck) {
          initialAppLockPrompted = true
        }
        _uiState.update { cur ->
          cur.copy(
            darkTheme = stored.darkTheme,
            lang = stored.lang,
            mode = stored.mode,
            alienScript = stored.alienScript,
            autoClearIdle = stored.autoClearIdle,
            compressFirst = stored.compressFirst,
            autoSave = stored.autoSave,
            vaultCipher = stored.vaultCipher,
            legacyMasterKey = stored.legacyMasterKey,
            appLockBioEnabled = stored.appLockBioEnabled,
            appLocked = if (wasFirstStartupCheck) stored.appLockBioEnabled else cur.appLocked,
            pwVaultBioEnabled = stored.pwVaultBioEnabled,
            mediaVaultBioEnabled = stored.mediaVaultBioEnabled,
          )
        }
        if (wasFirstStartupCheck && stored.appLockBioEnabled) {
          requestUnlockAppBiometric()
        }
        if (stored.autoClearIdle) resetIdleTimer()
      }
    }
  }

  fun notifyInteraction() {
    if (_uiState.value.autoClearIdle) {
      resetIdleTimer()
    }
  }

  private fun resetIdleTimer() {
    idleJob?.cancel()
    idleJob =
      viewModelScope.launch {
        delay(5 * 60 * 1000L)
        if (_uiState.value.autoClearIdle) {
          wipeAll()
          showToast(_uiState.value.strings.toastIdleCleared, false)
        }
      }
  }

  private fun postToast(text: String, isError: Boolean = false, resolver: ((AlienStrings, AppLang) -> String)? = null) {
    currentToastResolver = resolver
    val id = System.nanoTime()
    _uiState.update { it.copy(toast = ToastMessage(id, text, isError)) }
    toastJob?.cancel()
    toastJob =
      viewModelScope.launch {
        delay(if (isError) 4000L else 2000L)
        _uiState.update {
          if (it.toast?.id == id) {
            currentToastResolver = null
            it.copy(toast = null)
          } else {
            it
          }
        }
      }
  }

  private fun showToast(text: String, isError: Boolean = false) {
    postToast(text, isError, resolver = null)
  }

  private fun showToastRes(isError: Boolean = false, resolver: (AlienStrings, AppLang) -> String) {
    val cur = _uiState.value
    postToast(resolver(cur.strings, cur.lang), isError, resolver = resolver)
  }

  private fun setStatus(text: String, tone: StatusTone = StatusTone.NEUTRAL) {
    currentStatusResolver = null
    _uiState.update { it.copy(statusText = text, statusTone = tone) }
  }

  private fun setStatusRes(tone: StatusTone = StatusTone.NEUTRAL, resolver: (AlienStrings, AppLang) -> String) {
    currentStatusResolver = resolver
    _uiState.update { cur ->
      cur.copy(statusText = resolver(cur.strings, cur.lang), statusTone = tone)
    }
  }

  private fun clearStatusAndToast() {
    currentStatusResolver = null
    currentToastResolver = null
    toastJob?.cancel()
    _uiState.update { it.copy(statusText = "", statusTone = StatusTone.NEUTRAL, toast = null) }
  }

  private fun runBusy(statusMsg: String, block: suspend () -> Unit) {
    runBusyRes({ _, _ -> statusMsg }, isStaticStatus = true, block = block)
  }

  private fun runBusyRes(
    statusResolver: (AlienStrings, AppLang) -> String,
    isStaticStatus: Boolean = false,
    block: suspend () -> Unit,
  ) {
    if (_uiState.value.busy) return
    viewModelScope.launch {
      _uiState.update { it.copy(busy = true) }
      if (isStaticStatus) {
        val cur = _uiState.value
        setStatus(statusResolver(cur.strings, cur.lang), StatusTone.NEUTRAL)
      } else {
        setStatusRes(StatusTone.NEUTRAL, statusResolver)
      }
      try {
        block()
      } catch (e: CryptoException) {
        setStatusRes(StatusTone.ERROR) { s, _ -> s.errorFor(e.errorKey) }
        showToastRes(true) { s, _ -> s.errorFor(e.errorKey) }
        if (e.clearResult) {
          showOutput("", false, animate = false)
        }
      } catch (e: Exception) {
        setStatusRes(StatusTone.ERROR) { s, _ -> s.errSomethingWrong + (e.message ?: "Error") }
        showToastRes(true) { s, _ -> s.errSomethingWrong + (e.message ?: "Error") }
      } finally {
        _uiState.update { it.copy(busy = false) }
      }
    }
  }

  // ---------------- Top Bar & Mode ----------------

  fun toggleTheme(currentlyDark: Boolean) {
    notifyInteraction()
    val next = !currentlyDark
    _uiState.update { it.copy(darkTheme = next) }
    viewModelScope.launch { prefs.setDarkTheme(next) }
  }

  fun toggleLanguage() {
    notifyInteraction()
    val next = if (_uiState.value.lang == AppLang.FA) AppLang.EN else AppLang.FA
    val nextStrings = StringsRepo.forLang(next)
    _uiState.update { cur ->
      val updatedStatus = currentStatusResolver?.invoke(nextStrings, next) ?: cur.statusText
      val updatedToast =
        cur.toast?.let { t ->
          val resolved = currentToastResolver?.invoke(nextStrings, next)
          if (resolved != null) t.copy(text = resolved) else t
        }
      cur.copy(lang = next, statusText = updatedStatus, toast = updatedToast)
    }
    viewModelScope.launch { prefs.setLang(next) }
  }

  fun setMode(mode: EncryptionMode) {
    notifyInteraction()
    _uiState.update {
      val nextTab = if (mode == EncryptionMode.KX) MobileTab.EXCHANGE else it.activeTab
      it.copy(mode = mode, activeTab = nextTab)
    }
    viewModelScope.launch { prefs.setMode(mode) }
  }

  fun selectMobileTab(tab: MobileTab) {
    notifyInteraction()
    val changing = _uiState.value.activeTab != tab
    if (changing) {
      currentStatusResolver = null
      currentToastResolver = null
      toastJob?.cancel()
    }
    _uiState.update { cur ->
      val preservedMode = if (cur.mode == EncryptionMode.KX) EncryptionMode.AES else cur.mode
      if (changing) {
        cur.copy(
          activeTab = tab,
          mode = preservedMode,
          statusText = "",
          statusTone = StatusTone.NEUTRAL,
          toast = null,
        )
      } else {
        cur.copy(activeTab = tab, mode = preservedMode)
      }
    }
    if (tab == MobileTab.VAULT && !_uiState.value.mediaVaultUnlocked) {
      viewModelScope.launch {
        val mvExists = withContext(Dispatchers.IO) { MediaVaultEngine.exists(appContext) }
        _uiState.update { cur ->
          if (!cur.mediaVaultUnlocked && cur.mediaVaultExists != mvExists) {
            cur.copy(mediaVaultExists = mvExists)
          } else {
            cur
          }
        }
      }
    }
  }

  fun setQuickKeySheetOpen(open: Boolean) {
    notifyInteraction()
    _uiState.update { it.copy(quickKeySheetOpen = open) }
  }

  fun askWipe() {
    notifyInteraction()
    val s = _uiState.value.strings
    _uiState.update {
      it.copy(
        dialog =
          ActiveDialog.Confirm(
            title = s.wipeConfirmTitle,
            body = s.wipeConfirmBody,
            confirmLabel = s.wipeConfirmOk,
            onConfirm = {
              dismissDialog()
              wipeAll()
              showToast(_uiState.value.strings.toastClearedPage)
            },
          ),
      )
    }
  }

  private fun wipeAll() {
    kxOfferState = null
    kxSharedSecret = null
    pwVaultSessionPassword = null
    pendingVaultCreateRsa = null
    mediaVaultSessionPassword = null
    mediaVaultMasterKey?.fill(0)
    mediaVaultMasterKey = null
    pendingMediaImportUris = emptyList()
    currentStatusResolver = null
    scrambleJob?.cancel()
    workDir.listFiles()?.forEach { it.delete() }
    File(appContext.cacheDir, "qr_shared").listFiles()?.forEach { it.delete() }
    MediaVaultEngine.clearPreviews(appContext)
    _uiState.update {
      it.copy(
        keyInput = "",
        vaultUnlocked = false,
        vaultEntries = emptyList(),
        mediaVaultUnlocked = false,
        mediaVaultItems = emptyList(),
        pubPem = "",
        privPem = "",
        rsaPublicKey = null,
        rsaPrivateKey = null,
        pubStatus = KeyPillStatus.NOT_SET,
        privStatus = KeyPillStatus.NOT_SET,
        pubFingerprint = "",
        kxOfferOut = "",
        kxReplyIn = "",
        kxOfferIn = "",
        kxReplyOut = "",
        kxCheckCode = "",
        kxSecretReady = false,
        messageInput = "",
        resultOutput = "",
        displayedResult = "",
        resultIsCipher = false,
        statusText = "",
        statusTone = StatusTone.NEUTRAL,
        fileQueue = emptyList(),
      )
    }
  }

  // ---------------- AES Key & Master Vault ----------------

  fun onKeyInputChange(value: String) {
    notifyInteraction()
    _uiState.update { it.copy(keyInput = value) }
  }

  fun toggleKeyVisible() {
    notifyInteraction()
    _uiState.update { it.copy(keyVisible = !it.keyVisible) }
  }

  fun generateRandomKey() {
    notifyInteraction()
    val hexKey = AlienCodec.hex(AlienCrypto.randomBytes(32))
    _uiState.update { it.copy(keyInput = hexKey, keyVisible = true) }
    showToast(_uiState.value.strings.toastRandomKeyMade)
  }

  fun copyKey() {
    copyText(_uiState.value.keyInput)
  }

  fun pasteKey() {
    readClipboard()?.let { clip ->
      onKeyInputChange(clip)
      showToast(_uiState.value.strings.toastPasted)
    }
  }

  fun onSaveMasterClick() {
    notifyInteraction()
    val k = _uiState.value.keyInput.trim()
    if (k.isEmpty()) {
      showToast(_uiState.value.strings.toastEnterKeyFirst, true)
      return
    }
    if (_uiState.value.vaultUnlocked) {
      openAddVaultEntryDialog()
      return
    }
    pendingLockKey = k
    val s = _uiState.value.strings
    _uiState.update {
      it.copy(
        dialog =
          ActiveDialog.VaultPrompt(
            isCreate = true,
            title = s.vaultChooseTitle,
            purpose = VaultPromptPurpose.PW_VAULT_CREATE_FROM_KEY,
          ),
      )
    }
  }

  fun onLockLegacyMasterClick() {
    notifyInteraction()
    val k = _uiState.value.legacyMasterKey ?: return
    pendingLockKey = k
    val s = _uiState.value.strings
    _uiState.update {
      it.copy(
        dialog =
          ActiveDialog.VaultPrompt(
            isCreate = true,
            title = s.vaultChooseTitle,
            purpose = VaultPromptPurpose.PW_VAULT_CREATE_FROM_KEY,
          ),
      )
    }
  }

  fun onUseMasterClick(autoFillFirst: Boolean = false) {
    notifyInteraction()
    val state = _uiState.value
    if (state.vaultCipher == null) return
    pwVaultAutoFillOnUnlock = autoFillFirst
    val s = state.strings
    _uiState.update {
      it.copy(
        dialog =
          ActiveDialog.VaultPrompt(
            isCreate = false,
            title = s.vaultUnlockTitle,
            purpose = VaultPromptPurpose.PW_VAULT_UNLOCK,
            showBiometricOption = state.pwVaultBioEnabled,
          ),
      )
    }
  }

  fun openAddVaultEntryDialog() {
    notifyInteraction()
    val state = _uiState.value
    val s = state.strings
    pendingVaultCreateRsa = null
    when {
      state.vaultCipher == null -> {
        _uiState.update {
          it.copy(
            dialog =
              ActiveDialog.VaultPrompt(
                isCreate = true,
                title = s.vaultChooseTitle,
                purpose = VaultPromptPurpose.PW_VAULT_CREATE_AND_ADD,
              ),
          )
        }
      }
      !state.vaultUnlocked -> {
        pwVaultAutoFillOnUnlock = false
        _uiState.update {
          it.copy(
            dialog =
              ActiveDialog.VaultPrompt(
                isCreate = false,
                title = s.vaultUnlockTitle,
                purpose = VaultPromptPurpose.PW_VAULT_UNLOCK,
                showBiometricOption = state.pwVaultBioEnabled,
              ),
          )
        }
      }
      else -> {
        val prefillSecret = state.keyInput.trim()
        val label = if (state.vaultEntries.isEmpty() && prefillSecret.isNotEmpty()) s.vaultEntryDefaultLabel else ""
        _uiState.update {
          it.copy(dialog = ActiveDialog.AddVaultEntry(defaultLabel = label, defaultSecret = prefillSecret))
        }
      }
    }
  }

  fun onSaveRsaToVaultClick() {
    notifyInteraction()
    val state = _uiState.value
    val s = state.strings
    val pub = state.pubPem.trim()
    val priv = state.privPem.trim()
    if (pub.isEmpty() && priv.isEmpty()) {
      showToastRes(true) { st, _ -> st.toastNoKeysSave }
      return
    }
    val defaultLabel =
      when {
        pub.isNotEmpty() && priv.isNotEmpty() -> s.rsaDefaultLabelPair
        pub.isNotEmpty() -> s.rsaDefaultLabelPub
        else -> s.rsaDefaultLabelPriv
      }
    when {
      state.vaultCipher == null -> {
        pendingVaultCreateRsa = pub to priv
        _uiState.update {
          it.copy(
            dialog =
              ActiveDialog.VaultPrompt(
                isCreate = true,
                title = s.vaultChooseTitle,
                purpose = VaultPromptPurpose.PW_VAULT_CREATE_AND_ADD_RSA,
              ),
          )
        }
      }
      !state.vaultUnlocked -> {
        pendingVaultCreateRsa = pub to priv
        pwVaultAutoFillOnUnlock = false
        _uiState.update {
          it.copy(
            dialog =
              ActiveDialog.VaultPrompt(
                isCreate = false,
                title = s.vaultUnlockTitle,
                purpose = VaultPromptPurpose.PW_VAULT_UNLOCK_FOR_RSA_SAVE,
                showBiometricOption = state.pwVaultBioEnabled,
              ),
          )
        }
      }
      else -> {
        pendingVaultCreateRsa = null
        _uiState.update {
          it.copy(
            dialog =
              ActiveDialog.AddVaultEntry(
                defaultLabel = defaultLabel,
                defaultSecret = "",
                isRsa = true,
                rsaPubPem = pub,
                rsaPrivPem = priv,
              ),
          )
        }
      }
    }
  }

  fun saveNewVaultEntry(label: String, secret: String, note: String) {
    notifyInteraction()
    val state = _uiState.value
    val s = state.strings
    val dlg = state.dialog as? ActiveDialog.AddVaultEntry
    val cleanLabel = label.trim()
    val isRsa = dlg?.isRsa == true
    val cleanSecret = secret.trim()
    if (cleanLabel.isEmpty() || (!isRsa && cleanSecret.isEmpty()) ||
      (isRsa && dlg.rsaPubPem.isBlank() && dlg.rsaPrivPem.isBlank())
    ) {
      showToastRes(true) { st, _ -> st.vaultEntryNeedFields }
      return
    }
    val sessionPw = pwVaultSessionPassword ?: return
    dismissDialog()
    val newEntry =
      if (isRsa) {
        PasswordVaultEntry(
          id = UUID.randomUUID().toString(),
          label = cleanLabel,
          secret = state.pubFingerprint.ifEmpty { s.vaultRsaBadge },
          note = note.trim(),
          kind = VaultEntryKind.RSA_KEYPAIR,
          rsaPublicPem = dlg.rsaPubPem,
          rsaPrivatePem = dlg.rsaPrivPem,
        )
      } else {
        PasswordVaultEntry(
          id = UUID.randomUUID().toString(),
          label = cleanLabel,
          secret = cleanSecret,
          note = note.trim(),
        )
      }
    val nextList = _uiState.value.vaultEntries + newEntry
    runBusyRes({ st, _ -> st.statusLocking }) {
      val b64 = withContext(Dispatchers.Default) { VaultCrypto.encryptPasswordVault(nextList, sessionPw) }
      prefs.saveVault(b64)
      _uiState.update { it.copy(vaultEntries = nextList, vaultUnlocked = true) }
      setStatus("", StatusTone.NEUTRAL)
      showToastRes { st, _ -> st.vaultEntrySavedToast }
    }
  }

  fun useVaultEntry(entry: PasswordVaultEntry) {
    notifyInteraction()
    if (entry.kind == VaultEntryKind.RSA_KEYPAIR) {
      viewModelScope.launch {
        val pubText = entry.rsaPublicPem
        val privText = entry.rsaPrivatePem
        val parsedPub =
          withContext(Dispatchers.Default) {
            try {
              val pk = if (pubText.isNotBlank()) AlienCrypto.parsePublicKeyPem(pubText) else null
              val fp = pk?.let { AlienCrypto.fingerprint(it) } ?: ""
              pk to fp
            } catch (_: Exception) {
              null to ""
            }
          }
        val parsedPriv =
          withContext(Dispatchers.Default) {
            try {
              if (privText.isNotBlank()) AlienCrypto.parsePrivateKeyPem(privText, pubText) else null
            } catch (_: Exception) {
              null
            }
          }
        val effectivePub = parsedPub.first ?: parsedPriv?.derivedPublicKey
        val effectivePubPem =
          if (pubText.isNotBlank()) pubText else (parsedPriv?.derivedPublicPem ?: "")
        val effectiveFp =
          if (parsedPub.second.isNotEmpty()) {
            parsedPub.second
          } else {
            withContext(Dispatchers.Default) {
              effectivePub?.let { AlienCrypto.fingerprint(it) } ?: ""
            }
          }
        _uiState.update {
          it.copy(
            mode = EncryptionMode.RSA,
            pubPem = effectivePubPem,
            privPem = privText,
            rsaPublicKey = effectivePub,
            rsaPrivateKey = parsedPriv?.privateKey,
            pubStatus = if (effectivePub != null) KeyPillStatus.READY else KeyPillStatus.NOT_SET,
            privStatus = if (parsedPriv != null) KeyPillStatus.READY else KeyPillStatus.NOT_SET,
            pubFingerprint = effectiveFp,
          )
        }
        prefs.setMode(EncryptionMode.RSA)
        showToastRes { st, _ -> st.vaultRsaLoadedToast }
      }
      return
    }
    _uiState.update { it.copy(keyInput = entry.secret, mode = EncryptionMode.AES) }
    viewModelScope.launch { prefs.setMode(EncryptionMode.AES) }
    showToastRes { st, _ -> st.toastMasterLoaded }
  }

  fun deleteVaultEntry(entry: PasswordVaultEntry) {
    notifyInteraction()
    val sessionPw = pwVaultSessionPassword ?: return
    val nextList = _uiState.value.vaultEntries.filterNot { it.id == entry.id }
    runBusyRes({ st, _ -> st.statusLocking }) {
      val b64 = withContext(Dispatchers.Default) { VaultCrypto.encryptPasswordVault(nextList, sessionPw) }
      prefs.saveVault(b64)
      _uiState.update { it.copy(vaultEntries = nextList) }
      setStatus("", StatusTone.NEUTRAL)
      showToastRes { st, _ -> st.vaultEntryRemovedToast }
    }
  }

  fun lockPasswordVault() {
    notifyInteraction()
    pwVaultSessionPassword = null
    _uiState.update { it.copy(vaultUnlocked = false, vaultEntries = emptyList()) }
  }

  fun openPasswordVaultChangePassword() {
    notifyInteraction()
    val state = _uiState.value
    if (!state.vaultUnlocked || state.vaultCipher == null) return
    val s = state.strings
    _uiState.update {
      it.copy(
        dialog =
          ActiveDialog.VaultPrompt(
            isCreate = true,
            title = s.pwVaultChangePwTitle,
            purpose = VaultPromptPurpose.PW_VAULT_CHANGE_PW,
          ),
      )
    }
  }

  fun onForgetMasterClick() {
    notifyInteraction()
    val state = _uiState.value
    val s = state.strings
    if (state.vaultCipher != null) {
      _uiState.update {
        it.copy(
          dialog =
            ActiveDialog.VaultPrompt(
              isCreate = false,
              title = s.pwVaultDeletePromptTitle,
              purpose = VaultPromptPurpose.PW_VAULT_DELETE,
              subtitle = s.pwVaultDeletePromptBody,
              confirmLabel = s.vaultDeleteActionBtn,
            ),
        )
      }
      return
    }
    if (state.legacyMasterKey == null) return
    _uiState.update {
      it.copy(
        dialog =
          ActiveDialog.Confirm(
            title = s.forgetConfirmTitle,
            body = s.forgetConfirmBody,
            confirmLabel = s.forgetConfirmOk,
            onConfirm = {
              dismissDialog()
              pwVaultSessionPassword = null
              pwVaultBioBlob = null
              BiometricHelper.deleteKey(BiometricHelper.ALIAS_PW_VAULT)
              viewModelScope.launch {
                prefs.clearVault()
                _uiState.update { cur -> cur.copy(vaultUnlocked = false, vaultEntries = emptyList()) }
                showToast(_uiState.value.strings.toastMasterRemoved)
              }
            },
          ),
      )
    }
  }

  fun submitVaultPassword(pw1: String, pw2: String) {
    val dlg = _uiState.value.dialog as? ActiveDialog.VaultPrompt ?: return
    val s = _uiState.value.strings
    if (pw1.isEmpty()) {
      _uiState.update { it.copy(dialog = dlg.copy(error = s.vaultEnterPw)) }
      return
    }
    if (dlg.isCreate && pw1.length < 8) {
      _uiState.update { it.copy(dialog = dlg.copy(error = s.vaultMin8)) }
      return
    }
    if (dlg.isCreate && pw1 != pw2) {
      _uiState.update { it.copy(dialog = dlg.copy(error = s.vaultMismatch)) }
      return
    }

    when (dlg.purpose) {
      VaultPromptPurpose.PW_VAULT_CREATE_FROM_KEY -> {
        val keyToLock = pendingLockKey ?: return
        dismissDialog()
        runBusy(s.statusLocking) {
          val entry = PasswordVaultEntry(UUID.randomUUID().toString(), s.vaultEntryDefaultLabel, keyToLock)
          val initialEntries = listOf(entry)
          val b64Vault = withContext(Dispatchers.Default) { VaultCrypto.encryptPasswordVault(initialEntries, pw1) }
          prefs.saveVault(b64Vault)
          pendingLockKey = null
          pwVaultSessionPassword = pw1
          _uiState.update { it.copy(vaultUnlocked = true, vaultEntries = initialEntries) }
          setStatus("", StatusTone.NEUTRAL)
          showToast(s.toastMasterLocked)
        }
      }
      VaultPromptPurpose.PW_VAULT_CREATE_AND_ADD -> {
        dismissDialog()
        runBusyRes({ st, _ -> st.statusLocking }) {
          val b64Vault = withContext(Dispatchers.Default) { VaultCrypto.encryptPasswordVault(emptyList(), pw1) }
          prefs.saveVault(b64Vault)
          pwVaultSessionPassword = pw1
          val prefill = _uiState.value.keyInput.trim()
          val st = _uiState.value.strings
          _uiState.update {
            it.copy(
              vaultUnlocked = true,
              vaultEntries = emptyList(),
              dialog = ActiveDialog.AddVaultEntry(if (prefill.isNotEmpty()) st.vaultEntryDefaultLabel else "", prefill),
            )
          }
          setStatus("", StatusTone.NEUTRAL)
        }
      }
      VaultPromptPurpose.PW_VAULT_CREATE_AND_ADD_RSA -> {
        val rsaPair = pendingVaultCreateRsa ?: (_uiState.value.pubPem.trim() to _uiState.value.privPem.trim())
        pendingVaultCreateRsa = null
        dismissDialog()
        runBusyRes({ st, _ -> st.statusLocking }) {
          val b64Vault = withContext(Dispatchers.Default) { VaultCrypto.encryptPasswordVault(emptyList(), pw1) }
          prefs.saveVault(b64Vault)
          pwVaultSessionPassword = pw1
          val st = _uiState.value.strings
          val defaultLabel =
            when {
              rsaPair.first.isNotEmpty() && rsaPair.second.isNotEmpty() -> st.rsaDefaultLabelPair
              rsaPair.first.isNotEmpty() -> st.rsaDefaultLabelPub
              else -> st.rsaDefaultLabelPriv
            }
          _uiState.update {
            it.copy(
              vaultUnlocked = true,
              vaultEntries = emptyList(),
              dialog =
                ActiveDialog.AddVaultEntry(
                  defaultLabel = defaultLabel,
                  defaultSecret = "",
                  isRsa = true,
                  rsaPubPem = rsaPair.first,
                  rsaPrivPem = rsaPair.second,
                ),
            )
          }
          setStatus("", StatusTone.NEUTRAL)
        }
      }
      VaultPromptPurpose.PW_VAULT_UNLOCK,
      VaultPromptPurpose.PW_VAULT_UNLOCK_FOR_RSA_SAVE,
      VaultPromptPurpose.PW_VAULT_ENABLE_BIO, -> {
        val vaultB64 = _uiState.value.vaultCipher ?: return
        val shouldBindBio = dlg.purpose == VaultPromptPurpose.PW_VAULT_ENABLE_BIO
        if (dlg.purpose != VaultPromptPurpose.PW_VAULT_UNLOCK_FOR_RSA_SAVE) {
          pendingVaultCreateRsa = null
        }
        dismissDialog()
        unlockPasswordVaultWithPassword(vaultB64, pw1, bindBiometricAfter = shouldBindBio)
      }
      VaultPromptPurpose.PW_VAULT_CHANGE_PW -> {
        val curEntries = _uiState.value.vaultEntries
        val wasBioEnabled = _uiState.value.pwVaultBioEnabled
        dismissDialog()
        runBusy(s.statusLocking) {
          val b64 = withContext(Dispatchers.Default) { VaultCrypto.encryptPasswordVault(curEntries, pw1) }
          prefs.saveVault(b64)
          pwVaultSessionPassword = pw1
          if (wasBioEnabled) {
            prefs.setPwVaultBio(false, null)
            pwVaultBioBlob = null
            BiometricHelper.deleteKey(BiometricHelper.ALIAS_PW_VAULT)
            _uiState.update { it.copy(pwVaultBioEnabled = false) }
            launchEnablePwVaultBiometric(pw1)
          }
          setStatus("", StatusTone.NEUTRAL)
          showToastRes { st, _ -> st.pwVaultPwChangedToast }
        }
      }
      VaultPromptPurpose.PW_VAULT_DELETE -> {
        val vaultB64 = _uiState.value.vaultCipher ?: return
        viewModelScope.launch {
          val verified =
            withContext(Dispatchers.Default) {
              try {
                VaultCrypto.decryptPasswordVault(vaultB64, pw1, s.vaultEntryDefaultLabel)
                true
              } catch (_: Exception) {
                false
              }
            }
          if (!verified) {
            _uiState.update { cur ->
              val active = cur.dialog as? ActiveDialog.VaultPrompt
              if (active?.purpose == VaultPromptPurpose.PW_VAULT_DELETE) {
                cur.copy(dialog = active.copy(error = s.vaultWrong))
              } else {
                cur
              }
            }
            showToast(s.vaultWrong, true)
          } else {
            pwVaultSessionPassword = null
            pwVaultBioBlob = null
            BiometricHelper.deleteKey(BiometricHelper.ALIAS_PW_VAULT)
            prefs.clearVault()
            _uiState.update { cur ->
              cur.copy(
                dialog = ActiveDialog.None,
                vaultUnlocked = false,
                vaultEntries = emptyList(),
                pwVaultBioEnabled = false,
              )
            }
            setStatus("", StatusTone.NEUTRAL)
            showToast(s.toastMasterRemoved)
          }
        }
      }
      VaultPromptPurpose.MEDIA_VAULT_CREATE -> {
        dismissDialog()
        runBusy(s.statusLocking) {
          val idx = withContext(Dispatchers.IO) { MediaVaultEngine.createVault(appContext, pw1) }
          mediaVaultMasterKey?.fill(0)
          mediaVaultMasterKey = idx.masterKey
          mediaVaultSessionPassword = pw1
          _uiState.update {
            it.copy(mediaVaultExists = true, mediaVaultUnlocked = true, mediaVaultItems = emptyList())
          }
          setStatus("", StatusTone.NEUTRAL)
          val queued = pendingMediaImportUris
          pendingMediaImportUris = emptyList()
          if (queued.isNotEmpty()) {
            importMediaIntoUnlockedVault(queued, idx)
          } else {
            showToast(s.toastMasterLocked)
          }
        }
      }
      VaultPromptPurpose.MEDIA_VAULT_UNLOCK,
      VaultPromptPurpose.MEDIA_VAULT_ENABLE_BIO, -> {
        val shouldBindBio = dlg.purpose == VaultPromptPurpose.MEDIA_VAULT_ENABLE_BIO
        dismissDialog()
        unlockMediaVaultWithPassword(pw1, bindBiometricAfter = shouldBindBio)
      }
      VaultPromptPurpose.MEDIA_VAULT_CHANGE_PW -> {
        val master = mediaVaultMasterKey ?: return
        val curEntries = _uiState.value.mediaVaultItems.map { it.entry }
        val wasBioEnabled = _uiState.value.mediaVaultBioEnabled
        dismissDialog()
        runBusy(s.statusLocking) {
          withContext(Dispatchers.IO) {
            MediaVaultEngine.saveIndex(appContext, MediaVaultIndex(master, curEntries), pw1)
          }
          mediaVaultSessionPassword = pw1
          if (wasBioEnabled) {
            prefs.setMediaVaultBio(false, null)
            mediaVaultBioBlob = null
            BiometricHelper.deleteKey(BiometricHelper.ALIAS_MEDIA_VAULT)
            launchEnableMediaVaultBiometric(pw1)
          }
          setStatus("", StatusTone.NEUTRAL)
          showToast(s.mediaVaultPwChangedToast)
        }
      }
      VaultPromptPurpose.MEDIA_VAULT_DELETE -> {
        viewModelScope.launch {
          val verified =
            withContext(Dispatchers.IO) {
              try {
                val idx = MediaVaultEngine.unlockVault(appContext, pw1)
                idx.masterKey.fill(0)
                true
              } catch (_: Exception) {
                false
              }
            }
          if (!verified) {
            _uiState.update { cur ->
              val active = cur.dialog as? ActiveDialog.VaultPrompt
              if (active?.purpose == VaultPromptPurpose.MEDIA_VAULT_DELETE) {
                cur.copy(dialog = active.copy(error = s.vaultWrong))
              } else {
                cur
              }
            }
            showToast(s.vaultWrong, true)
          } else {
            mediaVaultSessionPassword = null
            mediaVaultMasterKey?.fill(0)
            mediaVaultMasterKey = null
            mediaVaultBioBlob = null
            BiometricHelper.deleteKey(BiometricHelper.ALIAS_MEDIA_VAULT)
            withContext(Dispatchers.IO) {
              MediaVaultEngine.wipeEntireVault(appContext)
              prefs.setMediaVaultBio(false, null)
            }
            _uiState.update { cur ->
              cur.copy(
                dialog = ActiveDialog.None,
                mediaVaultExists = false,
                mediaVaultUnlocked = false,
                mediaVaultItems = emptyList(),
                mediaVaultBioEnabled = false,
              )
            }
            setStatus("", StatusTone.NEUTRAL)
            showToast(s.mediaVaultDeletedToast)
          }
        }
      }
    }
  }

  private fun unlockPasswordVaultWithPassword(
    vaultB64: String,
    password: String,
    bindBiometricAfter: Boolean = false,
  ) {
    val s = _uiState.value.strings
    runBusy(s.statusUnlocking) {
      val entries =
        withContext(Dispatchers.Default) {
          try {
            VaultCrypto.decryptPasswordVault(vaultB64, password, s.vaultEntryDefaultLabel)
          } catch (_: Exception) {
            null
          }
        }
      if (entries == null) {
        setStatus(s.vaultWrong, StatusTone.ERROR)
        showToast(s.vaultWrong, true)
      } else {
        if (VaultCrypto.isLegacyFormat(vaultB64)) {
          val upgraded = withContext(Dispatchers.Default) { VaultCrypto.encryptPasswordVault(entries, password) }
          prefs.saveVault(upgraded)
        }
        pwVaultSessionPassword = password
        val fillKey = if (pwVaultAutoFillOnUnlock && entries.isNotEmpty() && pendingVaultCreateRsa == null) entries.first().secret else null
        pwVaultAutoFillOnUnlock = false
        val pendingRsa = pendingVaultCreateRsa
        pendingVaultCreateRsa = null
        val curStrings = _uiState.value.strings
        val nextDialog =
          if (pendingRsa != null && !bindBiometricAfter) {
            val defaultLabel =
              when {
                pendingRsa.first.isNotEmpty() && pendingRsa.second.isNotEmpty() -> curStrings.rsaDefaultLabelPair
                pendingRsa.first.isNotEmpty() -> curStrings.rsaDefaultLabelPub
                else -> curStrings.rsaDefaultLabelPriv
              }
            ActiveDialog.AddVaultEntry(
              defaultLabel = defaultLabel,
              defaultSecret = "",
              isRsa = true,
              rsaPubPem = pendingRsa.first,
              rsaPrivPem = pendingRsa.second,
            )
          } else {
            ActiveDialog.None
          }
        _uiState.update { cur ->
          cur.copy(
            vaultUnlocked = true,
            vaultEntries = entries,
            keyInput = fillKey ?: cur.keyInput,
            dialog = if (nextDialog != ActiveDialog.None) nextDialog else cur.dialog,
          )
        }
        setStatus("", StatusTone.NEUTRAL)
        if (bindBiometricAfter) {
          launchEnablePwVaultBiometric(password)
        } else if (nextDialog == ActiveDialog.None) {
          showToastRes { st, _ -> st.toastMasterLoaded }
        }
      }
    }
  }

  private fun unlockMediaVaultWithPassword(
    password: String,
    bindBiometricAfter: Boolean = false,
  ) {
    val s = _uiState.value.strings
    runBusy(s.statusUnlocking) {
      val idx =
        withContext(Dispatchers.IO) {
          try {
            val wasLegacy = MediaVaultEngine.isLegacyIndexFormat(appContext)
            val unlocked = MediaVaultEngine.unlockVault(appContext, password)
            if (wasLegacy) {
              MediaVaultEngine.saveIndex(appContext, unlocked, password)
            }
            unlocked
          } catch (_: Exception) {
            null
          }
        }
      if (idx == null) {
        pendingMediaImportUris = emptyList()
        setStatus(s.vaultWrong, StatusTone.ERROR)
        showToast(s.vaultWrong, true)
      } else {
        mediaVaultMasterKey?.fill(0)
        mediaVaultMasterKey = idx.masterKey
        mediaVaultSessionPassword = password
        val uiItems =
          withContext(Dispatchers.IO) {
            coroutineScope {
              idx.entries.map { entry ->
                async {
                  MediaVaultItemUi(entry, MediaVaultEngine.decryptThumbnailBitmap(appContext, entry.id, idx.masterKey))
                }
              }.awaitAll()
            }
          }
        _uiState.update {
          it.copy(mediaVaultExists = true, mediaVaultUnlocked = true, mediaVaultItems = uiItems)
        }
        setStatus("", StatusTone.NEUTRAL)
        val queued = pendingMediaImportUris
        pendingMediaImportUris = emptyList()
        when {
          bindBiometricAfter -> launchEnableMediaVaultBiometric(password)
          queued.isNotEmpty() -> importMediaIntoUnlockedVault(queued, idx)
          else -> showToast(s.toastMasterLoaded)
        }
      }
    }
  }

  // ---------------- Fingerprint / Biometric Lock ----------------

  private fun checkBiometricReadyToast(): Boolean {
    val s = _uiState.value.strings
    return when (BiometricHelper.checkAvailability(appContext)) {
      BiometricAvailability.READY -> true
      BiometricAvailability.NOT_ENROLLED -> {
        showToast(s.bioNotEnrolledToast, true)
        false
      }
      BiometricAvailability.NO_HARDWARE,
      BiometricAvailability.UNAVAILABLE, -> {
        showToast(s.bioNoHardwareToast, true)
        false
      }
    }
  }

  fun onToggleAppLockBiometric(enabled: Boolean) {
    notifyInteraction()
    val s = _uiState.value.strings
    if (!enabled) {
      syncLockPrefs.edit().putBoolean("app_lock_bio", false).apply()
      BiometricHelper.deleteKey(BiometricHelper.ALIAS_APP_LOCK)
      viewModelScope.launch { prefs.setAppLockBio(false) }
      _uiState.update { it.copy(appLockBioEnabled = false, appLocked = false) }
      showToast(s.bioDisabledToast)
      return
    }
    if (!checkBiometricReadyToast()) return
    when (val prep = BiometricHelper.prepareEncryptCipher(BiometricHelper.ALIAS_APP_LOCK)) {
      is CipherPrepResult.Ready -> {
        _uiState.update {
          it.copy(
            pendingBiometric =
              PendingBiometricRequest(
                id = System.nanoTime(),
                purpose = BiometricPurpose.ENABLE_APP_LOCK,
                title = s.bioPromptAppTitle,
                subtitle = s.bioPromptAppSubtitle,
                negativeText = s.cancelBtn,
                cipher = prep.cipher,
              ),
          )
        }
      }
      else -> showToast(s.bioFailedToast, true)
    }
  }

  fun lockAppNow() {
    notifyInteraction()
    if (!_uiState.value.appLockBioEnabled) return
    _uiState.update { it.copy(appLocked = true) }
    requestUnlockAppBiometric()
  }

  fun requestUnlockAppBiometric() {
    val s = _uiState.value.strings
    if (BiometricHelper.checkAvailability(appContext) != BiometricAvailability.READY) {
      // Device biometrics no longer enrolled/available; prevent permanent lockout
      syncLockPrefs.edit().putBoolean("app_lock_bio", false).apply()
      viewModelScope.launch { prefs.setAppLockBio(false) }
      _uiState.update { it.copy(appLockBioEnabled = false, appLocked = false) }
      showToast(s.bioNotEnrolledToast, true)
      return
    }
    when (val prep = BiometricHelper.prepareEncryptCipher(BiometricHelper.ALIAS_APP_LOCK)) {
      is CipherPrepResult.Ready -> {
        _uiState.update {
          it.copy(
            pendingBiometric =
              PendingBiometricRequest(
                id = System.nanoTime(),
                purpose = BiometricPurpose.VERIFY_APP_LOCK,
                title = s.bioPromptAppTitle,
                subtitle = s.bioPromptAppSubtitle,
                negativeText = s.cancelBtn,
                cipher = prep.cipher,
              ),
          )
        }
      }
      else -> {
        showToast(s.bioFailedToast, true)
      }
    }
  }

  fun onTogglePwVaultBiometric(enabled: Boolean) {
    notifyInteraction()
    val state = _uiState.value
    val s = state.strings
    if (!enabled) {
      pwVaultBioBlob = null
      BiometricHelper.deleteKey(BiometricHelper.ALIAS_PW_VAULT)
      viewModelScope.launch { prefs.setPwVaultBio(false, null) }
      _uiState.update { it.copy(pwVaultBioEnabled = false) }
      showToast(s.bioDisabledToast)
      return
    }
    if (state.vaultCipher == null) {
      showToast(s.bioNeedPwVaultFirstToast, true)
      return
    }
    if (!checkBiometricReadyToast()) return
    val sessionPw = pwVaultSessionPassword
    if (state.vaultUnlocked && sessionPw != null) {
      launchEnablePwVaultBiometric(sessionPw)
    } else {
      pwVaultAutoFillOnUnlock = false
      _uiState.update {
        it.copy(
          dialog =
            ActiveDialog.VaultPrompt(
              isCreate = false,
              title = s.vaultUnlockTitle,
              purpose = VaultPromptPurpose.PW_VAULT_ENABLE_BIO,
            ),
        )
      }
    }
  }

  private fun launchEnablePwVaultBiometric(password: String) {
    val s = _uiState.value.strings
    if (!checkBiometricReadyToast()) return
    when (val prep = BiometricHelper.prepareEncryptCipher(BiometricHelper.ALIAS_PW_VAULT)) {
      is CipherPrepResult.Ready -> {
        pendingBioSecret = password
        _uiState.update {
          it.copy(
            pendingBiometric =
              PendingBiometricRequest(
                id = System.nanoTime(),
                purpose = BiometricPurpose.ENABLE_PW_VAULT,
                title = s.bioPromptPwVaultEnableTitle,
                subtitle = s.bioPromptPwVaultSubtitle,
                negativeText = s.cancelBtn,
                cipher = prep.cipher,
              ),
          )
        }
      }
      else -> showToast(s.bioFailedToast, true)
    }
  }

  fun unlockPasswordVaultWithBiometric(autoFillFirst: Boolean = false) {
    notifyInteraction()
    val state = _uiState.value
    val s = state.strings
    val blob = pwVaultBioBlob
    if (!state.pwVaultBioEnabled || blob.isNullOrEmpty() || state.vaultCipher == null) {
      onUseMasterClick(autoFillFirst)
      return
    }
    if (!checkBiometricReadyToast()) return
    pwVaultAutoFillOnUnlock = autoFillFirst
    dismissDialog()
    when (val prep = BiometricHelper.prepareDecryptCipher(BiometricHelper.ALIAS_PW_VAULT, blob)) {
      is CipherPrepResult.Ready -> {
        _uiState.update {
          it.copy(
            pendingBiometric =
              PendingBiometricRequest(
                id = System.nanoTime(),
                purpose = BiometricPurpose.UNLOCK_PW_VAULT,
                title = s.bioPromptPwVaultUnlockTitle,
                subtitle = s.bioPromptPwVaultSubtitle,
                negativeText = s.bioUsePwFallbackBtn,
                cipher = prep.cipher,
              ),
          )
        }
      }
      CipherPrepResult.Invalidated -> {
        pwVaultBioBlob = null
        viewModelScope.launch { prefs.setPwVaultBio(false, null) }
        showToast(s.bioInvalidatedToast, true)
        onUseMasterClick(autoFillFirst)
      }
      CipherPrepResult.Failed -> showToast(s.bioFailedToast, true)
    }
  }

  fun onToggleMediaVaultBiometric(enabled: Boolean) {
    notifyInteraction()
    val state = _uiState.value
    val s = state.strings
    if (!enabled) {
      mediaVaultBioBlob = null
      BiometricHelper.deleteKey(BiometricHelper.ALIAS_MEDIA_VAULT)
      viewModelScope.launch { prefs.setMediaVaultBio(false, null) }
      _uiState.update { it.copy(mediaVaultBioEnabled = false) }
      showToast(s.bioDisabledToast)
      return
    }
    if (!state.mediaVaultExists) {
      showToast(s.bioNeedMediaVaultFirstToast, true)
      return
    }
    if (!checkBiometricReadyToast()) return
    val sessionPw = mediaVaultSessionPassword
    if (state.mediaVaultUnlocked && sessionPw != null) {
      launchEnableMediaVaultBiometric(sessionPw)
    } else {
      _uiState.update {
        it.copy(
          dialog =
            ActiveDialog.VaultPrompt(
              isCreate = false,
              title = s.mediaVaultUnlockTitle,
              purpose = VaultPromptPurpose.MEDIA_VAULT_ENABLE_BIO,
            ),
        )
      }
    }
  }

  private fun launchEnableMediaVaultBiometric(password: String) {
    val s = _uiState.value.strings
    if (!checkBiometricReadyToast()) return
    when (val prep = BiometricHelper.prepareEncryptCipher(BiometricHelper.ALIAS_MEDIA_VAULT)) {
      is CipherPrepResult.Ready -> {
        pendingBioSecret = password
        _uiState.update {
          it.copy(
            pendingBiometric =
              PendingBiometricRequest(
                id = System.nanoTime(),
                purpose = BiometricPurpose.ENABLE_MEDIA_VAULT,
                title = s.bioPromptMediaVaultEnableTitle,
                subtitle = s.bioPromptMediaVaultSubtitle,
                negativeText = s.cancelBtn,
                cipher = prep.cipher,
              ),
          )
        }
      }
      else -> showToast(s.bioFailedToast, true)
    }
  }

  fun unlockMediaVaultWithBiometric() {
    notifyInteraction()
    val state = _uiState.value
    val s = state.strings
    val blob = mediaVaultBioBlob
    if (!state.mediaVaultBioEnabled || blob.isNullOrEmpty() || !state.mediaVaultExists) {
      openMediaVaultUnlock()
      return
    }
    if (!checkBiometricReadyToast()) return
    dismissDialog()
    when (val prep = BiometricHelper.prepareDecryptCipher(BiometricHelper.ALIAS_MEDIA_VAULT, blob)) {
      is CipherPrepResult.Ready -> {
        _uiState.update {
          it.copy(
            pendingBiometric =
              PendingBiometricRequest(
                id = System.nanoTime(),
                purpose = BiometricPurpose.UNLOCK_MEDIA_VAULT,
                title = s.bioPromptMediaVaultUnlockTitle,
                subtitle = s.bioPromptMediaVaultSubtitle,
                negativeText = s.bioUsePwFallbackBtn,
                cipher = prep.cipher,
              ),
          )
        }
      }
      CipherPrepResult.Invalidated -> {
        mediaVaultBioBlob = null
        viewModelScope.launch { prefs.setMediaVaultBio(false, null) }
        showToast(s.bioInvalidatedToast, true)
        openMediaVaultUnlock()
      }
      CipherPrepResult.Failed -> showToast(s.bioFailedToast, true)
    }
  }

  fun onBiometricSuccess(req: PendingBiometricRequest, resultCipher: Cipher) {
    _uiState.update { cur ->
      if (cur.pendingBiometric?.id == req.id) cur.copy(pendingBiometric = null) else cur
    }
    val s = _uiState.value.strings
    when (req.purpose) {
      BiometricPurpose.ENABLE_APP_LOCK -> {
        if (BiometricHelper.verifyTokenWithCipher(resultCipher)) {
          syncLockPrefs.edit().putBoolean("app_lock_bio", true).apply()
          viewModelScope.launch { prefs.setAppLockBio(true) }
          _uiState.update { it.copy(appLockBioEnabled = true, appLocked = false) }
          showToast(s.bioEnabledToast)
        } else {
          showToast(s.bioFailedToast, true)
        }
      }
      BiometricPurpose.VERIFY_APP_LOCK -> {
        if (BiometricHelper.verifyTokenWithCipher(resultCipher)) {
          _uiState.update { it.copy(appLocked = false) }
        } else {
          showToast(s.bioFailedToast, true)
        }
      }
      BiometricPurpose.ENABLE_PW_VAULT -> {
        val secret = pendingBioSecret
        pendingBioSecret = null
        if (secret != null) {
          try {
            val blob = BiometricHelper.sealSecret(resultCipher, secret)
            pwVaultBioBlob = blob
            viewModelScope.launch { prefs.setPwVaultBio(true, blob) }
            _uiState.update { it.copy(pwVaultBioEnabled = true) }
            showToast(s.bioEnabledToast)
          } catch (_: Exception) {
            showToast(s.bioFailedToast, true)
          }
        }
      }
      BiometricPurpose.UNLOCK_PW_VAULT -> {
        val blob = pwVaultBioBlob
        val vaultB64 = _uiState.value.vaultCipher
        if (blob != null && vaultB64 != null) {
          try {
            val pw = BiometricHelper.unsealSecret(resultCipher, blob)
            unlockPasswordVaultWithPassword(vaultB64, pw)
          } catch (_: Exception) {
            pwVaultBioBlob = null
            BiometricHelper.deleteKey(BiometricHelper.ALIAS_PW_VAULT)
            viewModelScope.launch { prefs.setPwVaultBio(false, null) }
            _uiState.update { it.copy(pwVaultBioEnabled = false) }
            showToast(s.bioInvalidatedToast, true)
            onUseMasterClick(pwVaultAutoFillOnUnlock)
          }
        }
      }
      BiometricPurpose.ENABLE_MEDIA_VAULT -> {
        val secret = pendingBioSecret
        pendingBioSecret = null
        if (secret != null) {
          try {
            val blob = BiometricHelper.sealSecret(resultCipher, secret)
            mediaVaultBioBlob = blob
            viewModelScope.launch { prefs.setMediaVaultBio(true, blob) }
            _uiState.update { it.copy(mediaVaultBioEnabled = true) }
            showToast(s.bioEnabledToast)
          } catch (_: Exception) {
            showToast(s.bioFailedToast, true)
          }
        }
      }
      BiometricPurpose.UNLOCK_MEDIA_VAULT -> {
        val blob = mediaVaultBioBlob
        if (blob != null) {
          try {
            val pw = BiometricHelper.unsealSecret(resultCipher, blob)
            unlockMediaVaultWithPassword(pw)
          } catch (_: Exception) {
            mediaVaultBioBlob = null
            BiometricHelper.deleteKey(BiometricHelper.ALIAS_MEDIA_VAULT)
            viewModelScope.launch { prefs.setMediaVaultBio(false, null) }
            showToast(s.bioInvalidatedToast, true)
            openMediaVaultUnlock()
          }
        }
      }
    }
  }

  fun onBiometricError(req: PendingBiometricRequest, errorCode: Int, errMsg: String) {
    _uiState.update { cur ->
      if (cur.pendingBiometric?.id == req.id) cur.copy(pendingBiometric = null) else cur
    }
    pendingBioSecret = null
    val isUserCancel =
      errorCode == androidx.biometric.BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
        errorCode == androidx.biometric.BiometricPrompt.ERROR_USER_CANCELED ||
        errorCode == androidx.biometric.BiometricPrompt.ERROR_CANCELED
    if (errorCode == androidx.biometric.BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
      when (req.purpose) {
        BiometricPurpose.UNLOCK_PW_VAULT -> onUseMasterClick(pwVaultAutoFillOnUnlock)
        BiometricPurpose.UNLOCK_MEDIA_VAULT -> openMediaVaultUnlock()
        else -> Unit
      }
      return
    }
    if (!isUserCancel && errMsg.isNotEmpty()) {
      showToast(errMsg, true)
    }
  }

  // ---------------- Media Vault ----------------

  fun openMediaVaultCreate() {
    notifyInteraction()
    val s = _uiState.value.strings
    _uiState.update {
      it.copy(
        dialog =
          ActiveDialog.VaultPrompt(
            isCreate = true,
            title = s.mediaVaultChoosePwTitle,
            purpose = VaultPromptPurpose.MEDIA_VAULT_CREATE,
          ),
      )
    }
  }

  fun openMediaVaultUnlock() {
    notifyInteraction()
    val state = _uiState.value
    val s = state.strings
    _uiState.update {
      it.copy(
        dialog =
          ActiveDialog.VaultPrompt(
            isCreate = false,
            title = s.mediaVaultUnlockTitle,
            purpose = VaultPromptPurpose.MEDIA_VAULT_UNLOCK,
            showBiometricOption = state.mediaVaultBioEnabled,
          ),
      )
    }
  }

  fun openMediaVaultChangePassword() {
    notifyInteraction()
    if (!_uiState.value.mediaVaultUnlocked) return
    val s = _uiState.value.strings
    _uiState.update {
      it.copy(
        dialog =
          ActiveDialog.VaultPrompt(
            isCreate = true,
            title = s.mediaVaultChangePwTitle,
            purpose = VaultPromptPurpose.MEDIA_VAULT_CHANGE_PW,
          ),
      )
    }
  }

  fun importMediaToVault(uris: List<Uri>) {
    notifyInteraction()
    if (uris.isEmpty()) return
    val state = _uiState.value
    if (!state.mediaVaultExists) {
      pendingMediaImportUris = uris
      openMediaVaultCreate()
      return
    }
    if (!state.mediaVaultUnlocked || mediaVaultMasterKey == null || mediaVaultSessionPassword == null) {
      pendingMediaImportUris = uris
      openMediaVaultUnlock()
      return
    }
    val idx = MediaVaultIndex(mediaVaultMasterKey!!, state.mediaVaultItems.map { it.entry })
    runBusy(state.strings.mediaVaultEncrypting) {
      importMediaIntoUnlockedVault(uris, idx)
    }
  }

  private suspend fun importMediaIntoUnlockedVault(uris: List<Uri>, currentIdx: MediaVaultIndex) {
    val pw = mediaVaultSessionPassword ?: return
    val s = _uiState.value.strings
    val addedEntries = ArrayList<MediaVaultEntry>(uris.size)
    val addedUi = ArrayList<MediaVaultItemUi>(uris.size)

    withContext(Dispatchers.IO) {
      for (uri in uris) {
        val entry = MediaVaultEngine.importMediaUri(appContext, uri, currentIdx.masterKey)
        val thumb = MediaVaultEngine.decryptThumbnailBitmap(appContext, entry.id, currentIdx.masterKey)
        addedEntries.add(entry)
        addedUi.add(MediaVaultItemUi(entry, thumb))
      }
      val merged = addedEntries.reversed() + currentIdx.entries
      MediaVaultEngine.saveIndex(appContext, MediaVaultIndex(currentIdx.masterKey, merged), pw)
    }

    _uiState.update { cur ->
      cur.copy(mediaVaultItems = addedUi.reversed() + cur.mediaVaultItems)
    }
    setStatus("", StatusTone.NEUTRAL)
    showToast(StringsRepo.fmt(s.mediaVaultAddedToast, "n" to StringsRepo.locNum(addedEntries.size, _uiState.value.lang)))
    _uiState.update { it.copy(dialog = ActiveDialog.ConfirmRemoveOriginals(uris)) }
  }

  fun confirmRemoveOriginals(uris: List<Uri>) {
    notifyInteraction()
    dismissDialog()
    if (uris.isEmpty()) return
    val s = _uiState.value.strings

    viewModelScope.launch {
      val docUris = ArrayList<Uri>()
      val mediaUris = ArrayList<Uri>()
      for (uri in uris) {
        if (DocumentsContract.isDocumentUri(appContext, uri)) {
          docUris.add(uri)
        } else {
          mediaUris.add(uri)
        }
      }

      var deletedCount = 0
      var failedCount = 0
      withContext(Dispatchers.IO) {
        for (docUri in docUris) {
          val ok =
            try {
              DocumentsContract.deleteDocument(appContext.contentResolver, docUri)
            } catch (_: Exception) {
              false
            }
          if (ok) deletedCount++ else failedCount++
        }
      }

      if (mediaUris.isNotEmpty()) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          val launched =
            try {
              val pi = MediaStore.createDeleteRequest(appContext.contentResolver, mediaUris)
              _uiState.update {
                it.copy(pendingDeleteIntent = IntentSenderRequest.Builder(pi.intentSender).build())
              }
              true
            } catch (_: Exception) {
              false
            }
          if (!launched) {
            // Try direct contentResolver.delete as fallback (succeeds for owned media)
            var directOk = 0
            withContext(Dispatchers.IO) {
              for (mUri in mediaUris) {
                val rows =
                  try {
                    appContext.contentResolver.delete(mUri, null, null)
                  } catch (_: Exception) {
                    0
                  }
                if (rows > 0) directOk++
              }
            }
            if (directOk == mediaUris.size) {
              deletedCount += directOk
            } else {
              showToast(s.removeOriginalsUnsupportedToast, true)
              return@launch
            }
          } else {
            return@launch
          }
        } else {
          withContext(Dispatchers.IO) {
            for (mUri in mediaUris) {
              try {
                val rows = appContext.contentResolver.delete(mUri, null, null)
                if (rows > 0) deletedCount++ else failedCount++
              } catch (sec: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                  val sender = sec.userAction.actionIntent.intentSender
                  withContext(Dispatchers.Main) {
                    _uiState.update {
                      it.copy(pendingDeleteIntent = IntentSenderRequest.Builder(sender).build())
                    }
                  }
                  return@withContext
                } else {
                  failedCount++
                }
              } catch (_: Exception) {
                failedCount++
              }
            }
          }
        }
      }

      if (deletedCount > 0 && failedCount == 0) {
        showToast(s.removeOriginalsDoneToast)
      } else if (deletedCount > 0) {
        showToast(s.removeOriginalsPartialToast, true)
      } else if (failedCount > 0) {
        showToast(s.removeOriginalsUnsupportedToast, true)
      }
    }
  }

  fun onDeleteIntentResult(resultCode: Int) {
    _uiState.update { it.copy(pendingDeleteIntent = null) }
    if (resultCode == Activity.RESULT_OK) {
      showToastRes { st, _ -> st.removeOriginalsDoneToast }
    } else {
      showToastRes(true) { st, _ -> st.removeOriginalsPartialToast }
    }
  }

  fun onDeleteIntentFailed() {
    _uiState.update { it.copy(pendingDeleteIntent = null) }
    showToastRes(true) { st, _ -> st.removeOriginalsPartialToast }
  }

  fun openMediaVaultItem(entry: MediaVaultEntry) {
    notifyInteraction()
    val master = mediaVaultMasterKey ?: return
    val s = _uiState.value.strings
    runBusy(s.mediaVaultDecrypting) {
      val viewer =
        withContext(Dispatchers.IO) {
          MediaVaultEngine.clearPreviews(appContext)
          val ext = entry.displayName.substringAfterLast('.', if (entry.isVideo) "mp4" else "jpg")
          val out = File(MediaVaultEngine.previewDir(appContext), "preview_${entry.id}.$ext")
          MediaVaultEngine.decryptMediaToFile(appContext, entry, master, out)
          if (entry.isVideo) {
            ActiveDialog.MediaVaultViewer(entry = entry, videoFile = out)
          } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(out.absolutePath, bounds)
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            var sample = 1
            while (maxSide / sample > 2048) sample *= 2
            val bmp =
              BitmapFactory.decodeFile(
                out.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample },
              )
            out.delete()
            ActiveDialog.MediaVaultViewer(entry = entry, imageBitmap = bmp)
          }
        }
      setStatus("", StatusTone.NEUTRAL)
      _uiState.update { it.copy(dialog = viewer) }
    }
  }

  fun exportMediaVaultItem(entry: MediaVaultEntry) {
    notifyInteraction()
    val master = mediaVaultMasterKey ?: return
    val s = _uiState.value.strings
    runBusy(s.mediaVaultDecrypting) {
      val outFile =
        withContext(Dispatchers.IO) {
          val f = File(workDir, "export_${entry.id}_${entry.displayName}")
          MediaVaultEngine.decryptMediaToFile(appContext, entry, master, f)
        }
      val savedOk =
        withContext(Dispatchers.IO) {
          FileSaver.saveFileToDownloads(appContext, outFile, entry.displayName, entry.mimeType)
        }
      setStatus("", StatusTone.NEUTRAL)
      if (savedOk) {
        outFile.delete()
        showToast(StringsRepo.fmt(s.savedToDownloads, "name" to entry.displayName))
      } else {
        _uiState.update {
          it.copy(pendingSave = PendingSaveRequest(entry.displayName, entry.mimeType, sourceFile = outFile))
        }
      }
    }
  }

  fun askDeleteMediaVaultItem(entry: MediaVaultEntry) {
    notifyInteraction()
    val s = _uiState.value.strings
    _uiState.update {
      it.copy(
        dialog =
          ActiveDialog.Confirm(
            title = s.mediaVaultDeleteItemTitle,
            body = StringsRepo.fmt(s.mediaVaultDeleteItemBody, "name" to entry.displayName),
            confirmLabel = s.mediaVaultRemoveBtn,
            onConfirm = {
              dismissDialog()
              deleteMediaVaultItem(entry)
            },
          ),
      )
    }
  }

  private fun deleteMediaVaultItem(entry: MediaVaultEntry) {
    val master = mediaVaultMasterKey ?: return
    val pw = mediaVaultSessionPassword ?: return
    val s = _uiState.value.strings
    val nextUi = _uiState.value.mediaVaultItems.filterNot { it.entry.id == entry.id }
    runBusy(s.statusLocking) {
      withContext(Dispatchers.IO) {
        MediaVaultEngine.deleteMediaFiles(appContext, entry.id)
        MediaVaultEngine.saveIndex(appContext, MediaVaultIndex(master, nextUi.map { it.entry }), pw)
      }
      _uiState.update { it.copy(mediaVaultItems = nextUi) }
      setStatus("", StatusTone.NEUTRAL)
      showToast(s.mediaVaultDeletedItemToast)
    }
  }

  fun lockMediaVault() {
    notifyInteraction()
    mediaVaultSessionPassword = null
    mediaVaultMasterKey?.fill(0)
    mediaVaultMasterKey = null
    MediaVaultEngine.clearPreviews(appContext)
    _uiState.update { it.copy(mediaVaultUnlocked = false, mediaVaultItems = emptyList()) }
  }

  fun askDeleteEntireMediaVault() {
    notifyInteraction()
    if (!MediaVaultEngine.exists(appContext)) return
    val s = _uiState.value.strings
    _uiState.update {
      it.copy(
        dialog =
          ActiveDialog.VaultPrompt(
            isCreate = false,
            title = s.mediaVaultDeleteVaultTitle,
            purpose = VaultPromptPurpose.MEDIA_VAULT_DELETE,
            subtitle = s.mediaVaultDeletePromptBody,
            confirmLabel = s.vaultDeleteActionBtn,
          ),
      )
    }
  }

  // ---------------- RSA ----------------

  fun generateRsaKeys() {
    notifyInteraction()
    runBusyRes({ st, _ -> st.statusGenRsa }) {
      val res = withContext(Dispatchers.Default) { AlienCrypto.generateRsa2048() }
      val fp = withContext(Dispatchers.Default) { AlienCrypto.fingerprint(res.publicKey) }
      _uiState.update {
        it.copy(
          pubPem = res.publicPem,
          privPem = res.privatePem,
          rsaPublicKey = res.publicKey,
          rsaPrivateKey = res.privateKey,
          pubStatus = KeyPillStatus.READY,
          privStatus = KeyPillStatus.READY,
          pubFingerprint = fp,
        )
      }
      setStatusRes(StatusTone.OK) { st, _ -> st.statusGenRsaDone }
    }
  }

  fun onPubPemChange(text: String) {
    notifyInteraction()
    _uiState.update { it.copy(pubPem = text) }
    rsaPubDebounceJob?.cancel()
    rsaPubDebounceJob =
      viewModelScope.launch {
        delay(350L)
        parsePubNow(text)
      }
  }

  private suspend fun parsePubNow(text: String) {
    val result =
      withContext(Dispatchers.Default) {
        try {
          val pub = AlienCrypto.parsePublicKeyPem(text)
          val fp = pub?.let { AlienCrypto.fingerprint(it) } ?: ""
          Triple(pub, fp, null as String?)
        } catch (e: CryptoException) {
          Triple(null, "", _uiState.value.strings.errorFor(e.errorKey))
        } catch (_: Exception) {
          Triple(null, "", _uiState.value.strings.errInvalidKey)
        }
      }
    val (pub, fp, err) = result
    _uiState.update {
      it.copy(
        rsaPublicKey = pub,
        pubFingerprint = fp,
        pubStatus =
          when {
            err != null -> KeyPillStatus.INVALID
            pub != null -> KeyPillStatus.READY
            else -> KeyPillStatus.NOT_SET
          },
      )
    }
    if (err != null) setStatus(err, StatusTone.ERROR)
  }

  fun onPrivPemChange(text: String) {
    notifyInteraction()
    _uiState.update { it.copy(privPem = text) }
    rsaPrivDebounceJob?.cancel()
    rsaPrivDebounceJob =
      viewModelScope.launch {
        delay(350L)
        parsePrivNow(text)
      }
  }

  private suspend fun parsePrivNow(text: String) {
    val curPub = _uiState.value.pubPem
    val result =
      withContext(Dispatchers.Default) {
        try {
          val parsed = AlienCrypto.parsePrivateKeyPem(text, curPub)
          val fp = parsed?.derivedPublicKey?.let { AlienCrypto.fingerprint(it) }
          Triple(parsed, fp, null as String?)
        } catch (e: CryptoException) {
          Triple(null, null, _uiState.value.strings.errorFor(e.errorKey))
        } catch (_: Exception) {
          Triple(null, null, _uiState.value.strings.errInvalidKey)
        }
      }
    val (parsed, fp, err) = result
    _uiState.update { cur ->
      var next =
        cur.copy(
          rsaPrivateKey = parsed?.privateKey,
          privStatus =
            when {
              err != null -> KeyPillStatus.INVALID
              parsed != null -> KeyPillStatus.READY
              else -> KeyPillStatus.NOT_SET
            },
        )
      if (parsed?.derivedPublicKey != null && parsed.derivedPublicPem != null && cur.pubPem.isBlank()) {
        next =
          next.copy(
            rsaPublicKey = parsed.derivedPublicKey,
            pubPem = parsed.derivedPublicPem,
            pubStatus = KeyPillStatus.READY,
            pubFingerprint = fp ?: "",
          )
      }
      next
    }
    if (err != null) setStatus(err, StatusTone.ERROR)
  }

  fun togglePrivRevealed() {
    notifyInteraction()
    _uiState.update { it.copy(privRevealed = !it.privRevealed) }
  }

  fun importPemFromUri(uri: Uri) {
    notifyInteraction()
    viewModelScope.launch {
      try {
        try {
          appContext.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {
        }
        val size = withContext(Dispatchers.IO) { FileCryptoEngine.resolveUriMeta(appContext, uri).second }
        if (size > 2_000_000L) {
          showToastRes(true) { st, _ -> st.toastFileTooLarge2MB }
          return@launch
        }
        val text =
          withContext(Dispatchers.IO) {
            appContext.contentResolver.openInputStream(uri)?.use {
              String(it.readBytes(), StandardCharsets.UTF_8)
            }
          }
        if (text == null) {
          showToastRes(true) { st, _ -> st.toastFileOpenFailed }
          return@launch
        }
        val pubMatch = Regex("-----BEGIN PUBLIC KEY-----[\\s\\S]*?-----END PUBLIC KEY-----").find(text)?.value
        val privMatch = Regex("-----BEGIN PRIVATE KEY-----[\\s\\S]*?-----END PRIVATE KEY-----").find(text)?.value
        if (pubMatch == null && privMatch == null) {
          showToastRes(true) { st, _ -> st.toastNoPem }
          return@launch
        }
        if (pubMatch != null) {
          _uiState.update { it.copy(pubPem = pubMatch) }
          parsePubNow(pubMatch)
        }
        if (privMatch != null) {
          _uiState.update { it.copy(privPem = privMatch) }
          parsePrivNow(privMatch)
        }
        showToastRes { st, _ -> st.toastKeyImported }
      } catch (_: Exception) {
        showToastRes(true) { st, _ -> st.toastFileOpenFailed }
      }
    }
  }

  fun saveSingleRsaPemToDownloads(isPrivate: Boolean) {
    notifyInteraction()
    val pem = if (isPrivate) _uiState.value.privPem.trim() else _uiState.value.pubPem.trim()
    val fname = if (isPrivate) "private_key.pem" else "public_key.pem"
    if (pem.isEmpty()) {
      showToastRes(true) { st, _ -> st.toastNoKeysSave }
      return
    }
    viewModelScope.launch(Dispatchers.IO) {
      val ok =
        try {
          val f = File(workDir, fname).apply { writeText(pem, StandardCharsets.UTF_8) }
          FileSaver.saveFileToDownloads(appContext, f, fname, "application/x-pem-file")
        } catch (_: Exception) {
          false
        }
      withContext(Dispatchers.Main) {
        if (ok) {
          showToastRes { st, _ ->
            if (isPrivate) st.toastKeysSaved else StringsRepo.fmt(st.rsaPemSavedToast, "name" to fname)
          }
        } else {
          enqueuePendingSaves(listOf(PendingSaveRequest(fname, "application/x-pem-file", textContent = pem)))
        }
      }
    }
  }

  fun saveRsaKeysToDownloads() {
    notifyInteraction()
    val priv = _uiState.value.privPem.trim()
    val pub = _uiState.value.pubPem.trim()
    if (priv.isEmpty() && pub.isEmpty()) {
      showToastRes(true) { st, _ -> st.toastNoKeysSave }
      return
    }
    viewModelScope.launch(Dispatchers.IO) {
      val failedFallbacks = ArrayList<PendingSaveRequest>(2)
      if (priv.isNotEmpty()) {
        val privOk =
          try {
            val f = File(workDir, "private_key.pem").apply { writeText(priv, StandardCharsets.UTF_8) }
            FileSaver.saveFileToDownloads(appContext, f, "private_key.pem", "application/x-pem-file")
          } catch (_: Exception) {
            false
          }
        if (!privOk) {
          failedFallbacks.add(PendingSaveRequest("private_key.pem", "application/x-pem-file", textContent = priv))
        }
      }
      if (pub.isNotEmpty()) {
        val pubOk =
          try {
            val f = File(workDir, "public_key.pem").apply { writeText(pub, StandardCharsets.UTF_8) }
            FileSaver.saveFileToDownloads(appContext, f, "public_key.pem", "application/x-pem-file")
          } catch (_: Exception) {
            false
          }
        if (!pubOk) {
          failedFallbacks.add(PendingSaveRequest("public_key.pem", "application/x-pem-file", textContent = pub))
        }
      }
      withContext(Dispatchers.Main) {
        if (failedFallbacks.isEmpty()) {
          showToastRes { st, _ -> st.toastKeysSaved }
        } else {
          enqueuePendingSaves(failedFallbacks)
        }
      }
    }
  }

  // ---------------- Key Exchange ----------------

  fun setKxProtocol(protocol: KxProtocol) {
    notifyInteraction()
    _uiState.update { it.copy(kxProtocol = protocol) }
  }

  fun kxStart() {
    notifyInteraction()
    runBusyRes({ st, _ -> st.statusMakingOffer }) {
      val hybrid = _uiState.value.kxProtocol == KxProtocol.HYBRID
      val alien = _uiState.value.alienScript
      val offer = withContext(Dispatchers.Default) { AlienCrypto.kxStart(hybrid, alien) }
      kxOfferState = offer
      _uiState.update {
        it.copy(
          kxOfferOut = offer.offerEncoded,
          kxSecretReady = false,
          kxCheckCode = "",
        )
      }
      setStatusRes(StatusTone.OK) { st, _ -> st.statusOfferReady }
    }
  }

  fun onKxReplyInChange(text: String) {
    notifyInteraction()
    _uiState.update { it.copy(kxReplyIn = text) }
    followKxFormat(text)
  }

  fun onKxOfferInChange(text: String) {
    notifyInteraction()
    _uiState.update { it.copy(kxOfferIn = text) }
    followKxFormat(text)
  }

  private fun followKxFormat(text: String) {
    val detected = AlienCodec.detectKxFormat(text) ?: return
    if (detected != _uiState.value.alienScript) {
      setAlienScript(detected, silent = false)
      showToastRes { st, _ -> if (detected) st.toastSwitchedAlien else st.toastSwitchedBase64 }
    }
  }

  fun kxRespond() {
    notifyInteraction()
    val offerText = _uiState.value.kxOfferIn
    followKxFormat(offerText)
    runBusyRes({ st, _ -> st.statusMakingReply }) {
      val alien = _uiState.value.alienScript
      val res = withContext(Dispatchers.Default) { AlienCrypto.kxRespond(offerText, alien) }
      kxSharedSecret = res.sharedSecret
      kxOfferState = null
      _uiState.update {
        it.copy(
          kxReplyOut = res.replyEncoded,
          kxCheckCode = res.checkCode,
          kxResultIsHybrid = res.isHybrid,
          kxSecretReady = true,
        )
      }
      setStatusRes(StatusTone.OK) { st, _ -> st.statusReplyReady }
    }
  }

  fun kxFinish() {
    notifyInteraction()
    val replyText = _uiState.value.kxReplyIn
    followKxFormat(replyText)
    runBusyRes({ st, _ -> st.statusFinishing }) {
      val res = withContext(Dispatchers.Default) { AlienCrypto.kxFinish(replyText, kxOfferState) }
      kxSharedSecret = res.sharedSecret
      kxOfferState = null
      _uiState.update {
        it.copy(
          kxCheckCode = res.checkCode,
          kxResultIsHybrid = res.isHybrid,
          kxSecretReady = true,
        )
      }
      setStatusRes(StatusTone.OK) { st, _ -> st.statusSharedReady }
    }
  }

  fun kxUseAsKey() {
    notifyInteraction()
    val sec = kxSharedSecret ?: return
    currentStatusResolver = null
    _uiState.update {
      it.copy(
        keyInput = AlienCodec.hex(sec),
        keyVisible = true,
        mode = EncryptionMode.AES,
        activeTab = MobileTab.MESSAGE,
        statusText = "",
        statusTone = StatusTone.NEUTRAL,
      )
    }
    viewModelScope.launch { prefs.setMode(EncryptionMode.AES) }
    showToastRes { st, _ -> st.toastKxSetKey }
  }

  fun kxCopySecret() {
    notifyInteraction()
    val sec = kxSharedSecret
    if (sec == null) {
      showToast(_uiState.value.strings.toastNoSecretYet, true)
    } else {
      copyText(AlienCodec.hex(sec))
    }
  }

  // ---------------- QR Show & Scan ----------------

  fun showQrFor(target: QrTarget) {
    notifyInteraction()
    val s = _uiState.value.strings
    val rawText =
      when (target) {
        QrTarget.OFFER_OUT -> _uiState.value.kxOfferOut
        QrTarget.REPLY_OUT -> _uiState.value.kxReplyOut
        QrTarget.REPLY_IN -> _uiState.value.kxReplyIn
        QrTarget.OFFER_IN -> _uiState.value.kxOfferIn
      }
    if (rawText.trim().isEmpty()) {
      showToast(s.errNothingShow, true)
      return
    }
    viewModelScope.launch {
      try {
        val bmp =
          withContext(Dispatchers.Default) {
            val rawBytes = AlienCodec.unpack(rawText)
            QrUtils.generateQrBitmap(AlienCodec.b64(rawBytes))
          }
        _uiState.update { it.copy(dialog = ActiveDialog.QrShow(bmp)) }
      } catch (e: CryptoException) {
        showToast(s.errorFor(e.errorKey), true)
      } catch (e: Exception) {
        showToast(e.message ?: s.qrFailed, true)
      }
    }
  }

  fun openQrScanner(target: QrTarget, permissionDenied: Boolean = false) {
    notifyInteraction()
    val s = _uiState.value.strings
    val msg = if (permissionDenied) s.qrPermissionNeeded else s.qrPoint
    _uiState.update { it.copy(dialog = ActiveDialog.QrScan(target, msg)) }
  }

  fun setQrScanCameraUnavailable() {
    val cur = _uiState.value.dialog as? ActiveDialog.QrScan ?: return
    _uiState.update { it.copy(dialog = cur.copy(message = _uiState.value.strings.cameraUnavailable)) }
  }

  fun setQrScanCameraActive() {
    val cur = _uiState.value.dialog as? ActiveDialog.QrScan ?: return
    _uiState.update { it.copy(dialog = cur.copy(message = _uiState.value.strings.qrPoint)) }
  }

  fun copyQrImage(bitmap: Bitmap) {
    notifyInteraction()
    viewModelScope.launch {
      val uri =
        withContext(Dispatchers.IO) {
          try {
            FileSaver.createQrContentUri(appContext, bitmap)
          } catch (_: Exception) {
            null
          }
        }
      val copied = uri != null && FileSaver.setClipboardUri(appContext, "Alien QR Code", uri)
      val s = _uiState.value.strings
      showToast(if (copied) s.toastQrCopied else s.qrFailed, !copied)
    }
  }

  fun onQrDecoded(text: String) {
    val cur = _uiState.value.dialog as? ActiveDialog.QrScan ?: return
    val clean = text.trim()
    dismissDialog()
    when (cur.target) {
      QrTarget.REPLY_IN -> onKxReplyInChange(clean)
      QrTarget.OFFER_IN -> onKxOfferInChange(clean)
      else -> Unit
    }
    showToast(_uiState.value.strings.toastQrRead)
  }

  fun decodeQrFromImageUri(uri: Uri) {
    viewModelScope.launch {
      val s = _uiState.value.strings
      val decoded =
        withContext(Dispatchers.IO) {
          try {
            val bmp =
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(appContext.contentResolver, uri)) { decoder, info, _ ->
                  decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                  val maxDim = maxOf(info.size.width, info.size.height)
                  if (maxDim > 2000) {
                    val sample = (maxDim / 1400).coerceAtLeast(2)
                    decoder.setTargetSampleSize(sample)
                  }
                }
              } else {
                @Suppress("DEPRECATION")
                MediaStore.Images.Media.getBitmap(appContext.contentResolver, uri)
              }
            QrUtils.decodeFromBitmap(bmp)
          } catch (_: Exception) {
            null
          }
        }
      if (decoded != null) {
        onQrDecoded(decoded)
      } else {
        val cur = _uiState.value.dialog as? ActiveDialog.QrScan ?: return@launch
        _uiState.update { it.copy(dialog = cur.copy(message = s.qrNotFound)) }
      }
    }
  }

  fun dismissDialog() {
    if (_uiState.value.dialog is ActiveDialog.MediaVaultViewer) {
      MediaVaultEngine.clearPreviews(appContext)
    }
    _uiState.update { it.copy(dialog = ActiveDialog.None) }
  }

  // ---------------- Message Encryption & Decryption ----------------

  fun onMessageInputChange(text: String) {
    notifyInteraction()
    _uiState.update { it.copy(messageInput = text) }
  }

  fun setAlienScript(enabled: Boolean, silent: Boolean = true) {
    notifyInteraction()
    _uiState.update { cur ->
      val repackedOffer = repackIfValid(cur.kxOfferOut, enabled)
      val repackedReply = repackIfValid(cur.kxReplyOut, enabled)
      cur.copy(
        alienScript = enabled,
        kxOfferOut = repackedOffer,
        kxReplyOut = repackedReply,
      )
    }
    viewModelScope.launch { prefs.setAlienScript(enabled) }
  }

  private fun repackIfValid(text: String, alien: Boolean): String {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return text
    return try {
      AlienCodec.pack(AlienCodec.unpack(trimmed), alien)
    } catch (_: Exception) {
      text
    }
  }

  fun setCopyAfterEncrypt(enabled: Boolean) {
    notifyInteraction()
    _uiState.update { it.copy(copyAfterEncrypt = enabled) }
  }

  fun setAutoClearIdle(enabled: Boolean) {
    notifyInteraction()
    _uiState.update { it.copy(autoClearIdle = enabled) }
    if (enabled) resetIdleTimer() else idleJob?.cancel()
    viewModelScope.launch { prefs.setAutoClearIdle(enabled) }
  }

  fun encryptMessage(reducedMotion: Boolean) {
    notifyInteraction()
    val state = _uiState.value
    runBusyRes({ st, _ -> st.statusEncrypting }) {
      val res =
        withContext(Dispatchers.Default) {
          AlienCrypto.encryptMessage(
            plainText = state.messageInput,
            mode = state.mode,
            keyInput = state.keyInput,
            rsaPub = state.rsaPublicKey,
            alienScript = state.alienScript,
          )
        }
      showOutput(res.output, isCipher = true, animate = state.alienScript && !reducedMotion)
      setStatusRes(StatusTone.OK) { st, _ -> StringsRepo.fmt(st.encryptedWithStatus, "h" to res.algorithmLabel) }
      if (state.copyAfterEncrypt) {
        copyText(res.output)
      }
    }
  }

  fun decryptMessage() {
    notifyInteraction()
    val state = _uiState.value
    runBusyRes({ st, _ -> st.statusDecrypting }) {
      val plain =
        withContext(Dispatchers.Default) {
          AlienCrypto.decryptMessage(
            cipherText = state.messageInput,
            mode = state.mode,
            keyInput = state.keyInput,
            rsaPriv = state.rsaPrivateKey,
          )
        }
      showOutput(plain, isCipher = false, animate = false)
      setStatusRes(StatusTone.OK) { st, _ -> st.statusDecryptedDone }
    }
  }

  private fun showOutput(text: String, isCipher: Boolean, animate: Boolean) {
    scrambleJob?.cancel()
    _uiState.update {
      it.copy(
        resultOutput = text,
        displayedResult = text,
        resultIsCipher = isCipher,
      )
    }
    if (animate && text.isNotEmpty()) {
      scrambleJob =
        viewModelScope.launch {
          val duration = minOf(900L, 300L + text.length * 2L)
          val start = System.currentTimeMillis()
          val pool =
            if (AlienCodec.isG(text)) AlienCodec.G
            else "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray()
          while (true) {
            val elapsed = System.currentTimeMillis() - start
            val p = elapsed.toFloat() / duration.toFloat()
            if (p >= 1f) {
              _uiState.update { it.copy(displayedResult = text) }
              break
            }
            val revealCount = (p * text.length).toInt().coerceIn(0, text.length)
            val tail = CharArray(14) { pool[(Math.random() * pool.size).toInt()] }
            val preview = text.substring(0, revealCount) + String(tail)
            _uiState.update { it.copy(displayedResult = preview) }
            delay(16L)
          }
        }
    }
  }

  fun swapMessageAndResult() {
    notifyInteraction()
    val curIn = _uiState.value.messageInput
    val curOut = _uiState.value.resultOutput
    _uiState.update { it.copy(messageInput = curOut) }
    showOutput(curIn, isCipher = AlienCodec.looksLikeCipher(curIn), animate = false)
    setStatus("", StatusTone.NEUTRAL)
  }

  fun clearMessageAndResult() {
    notifyInteraction()
    _uiState.update { it.copy(messageInput = "") }
    showOutput("", isCipher = false, animate = false)
    setStatus("", StatusTone.NEUTRAL)
  }

  fun shareResult() {
    notifyInteraction()
    val out = _uiState.value.resultOutput
    if (out.isEmpty()) {
      showToastRes(true) { st, _ -> st.toastNothingShare }
    } else if (!FileSaver.shareText(appContext, out)) {
      showToastRes(true) { st, _ -> st.toastShareFailed }
    }
  }

  fun requestSaveResultTxt() {
    notifyInteraction()
    val out = _uiState.value.resultOutput
    if (out.isEmpty()) {
      showToastRes(true) { st, _ -> st.toastNothingSave }
      return
    }
    enqueuePendingSaves(listOf(PendingSaveRequest("alien-message.txt", "text/plain", textContent = out)))
  }

  // ---------------- Files ----------------

  fun notifyNoFilePicker() {
    showToastRes(true) { st, _ -> st.toastNoFilePicker }
  }

  fun promptNoFilePicker(target: InAppPickerTarget, detail: String? = null) {
    notifyInteraction()
    val s = _uiState.value.strings
    val body =
      if (detail.isNullOrBlank()) {
        s.noPickerDialogBody
      } else {
        "${s.noPickerDialogBody}\n\n($detail)"
      }
    _uiState.update {
      it.copy(
        dialog =
          ActiveDialog.Confirm(
            title = s.noPickerDialogTitle,
            body = body,
            confirmLabel = s.noPickerUseBuiltInBtn,
            onConfirm = { openInAppFilePicker(target) },
          ),
      )
    }
  }

  fun notifyFileOpenFailed() {
    showToastRes(true) { st, _ -> st.toastFileOpenFailed }
  }

  fun openInAppFilePicker(target: InAppPickerTarget) {
    notifyInteraction()
    _uiState.update { it.copy(dialog = ActiveDialog.InAppFileBrowser(target)) }
  }

  fun onInAppPickerResult(target: InAppPickerTarget, uris: List<Uri>) {
    dismissDialog()
    if (uris.isEmpty()) return
    when (target) {
      InAppPickerTarget.FILES -> addFileUris(uris)
      InAppPickerTarget.FOLDER -> addFolderUri(uris.first())
      InAppPickerTarget.PEM -> importPemFromUri(uris.first())
      InAppPickerTarget.VAULT_MEDIA -> importMediaToVault(uris)
      InAppPickerTarget.QR_IMAGE -> decodeQrFromImageUri(uris.first())
    }
  }

  fun addFileUris(uris: List<Uri>) {
    notifyInteraction()
    if (uris.isEmpty()) return
    viewModelScope.launch {
      var anyFailed = false
      val items =
        withContext(Dispatchers.IO) {
          uris.mapNotNull { uri ->
            try {
              try {
                appContext.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
              } catch (_: Exception) {
              }
              val (name, size) = FileCryptoEngine.resolveUriMeta(appContext, uri)
              QueuedFileItem(
                id = UUID.randomUUID().toString(),
                displayName = name,
                baseName = null,
                uri = uri,
                size = size,
              )
            } catch (_: Exception) {
              anyFailed = true
              null
            }
          }
        }
      if (items.isNotEmpty()) {
        _uiState.update { it.copy(fileQueue = it.fileQueue + items) }
      } else if (anyFailed) {
        showToastRes(true) { st, _ -> st.toastFileOpenFailed }
      }
    }
  }

  fun addFolderUri(treeUri: Uri) {
    notifyInteraction()
    viewModelScope.launch {
      try {
        try {
          appContext.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {
        }
        val (name, entries) = withContext(Dispatchers.IO) { FileCryptoEngine.collectFolderEntries(appContext, treeUri) }
        if (entries.isEmpty()) {
          showToastRes(true) { st, _ -> st.errEmptyFolder }
          return@launch
        }
        val totalSize = entries.sumOf { it.size }
        val item =
          QueuedFileItem(
            id = UUID.randomUUID().toString(),
            displayName = "$name.zip",
            baseName = name,
            uri = null,
            size = totalSize,
            folderEntries = entries,
          )
        _uiState.update { it.copy(fileQueue = it.fileQueue + item) }
      } catch (_: Exception) {
        showToastRes(true) { st, _ -> st.toastFileOpenFailed }
      }
    }
  }

  fun removeFileItem(id: String) {
    notifyInteraction()
    _uiState.update { cur ->
      cur.copy(fileQueue = cur.fileQueue.filterNot { it.id == id })
    }
  }

  fun clearFileList() {
    notifyInteraction()
    _uiState.update { it.copy(fileQueue = emptyList()) }
  }

  fun setCompressFirst(enabled: Boolean) {
    notifyInteraction()
    _uiState.update { it.copy(compressFirst = enabled) }
    viewModelScope.launch { prefs.setCompressFirst(enabled) }
  }

  fun setAutoSave(enabled: Boolean) {
    notifyInteraction()
    _uiState.update { it.copy(autoSave = enabled) }
    viewModelScope.launch { prefs.setAutoSave(enabled) }
  }

  fun runFiles(decrypt: Boolean) {
    notifyInteraction()
    val state = _uiState.value
    if (state.fileQueue.isEmpty()) {
      showToastRes(true) { st, _ -> st.errAddFiles }
      setStatusRes(StatusTone.ERROR) { st, _ -> st.errAddFiles }
      return
    }
    if (state.mode == EncryptionMode.AES) {
      if (state.keyInput.trim().isEmpty()) {
        showToastRes(true) { st, _ -> st.errEnterKey }
        setStatusRes(StatusTone.ERROR) { st, _ -> st.errEnterKey }
        return
      }
    } else if (state.mode == EncryptionMode.RSA) {
      if (decrypt && state.rsaPrivateKey == null) {
        showToastRes(true) { st, _ -> st.errAddPriv }
        setStatusRes(StatusTone.ERROR) { st, _ -> st.errAddPriv }
        return
      }
      if (!decrypt && state.rsaPublicKey == null) {
        showToastRes(true) { st, _ -> st.errAddPub }
        setStatusRes(StatusTone.ERROR) { st, _ -> st.errAddPub }
        return
      }
    }

    runBusyRes({ st, _ -> if (decrypt) st.statusDecryptingFiles else st.statusEncryptingFiles }) {
      var okCount = 0
      val total = _uiState.value.fileQueue.size
      val snapshotIds = _uiState.value.fileQueue.map { it.id }

      for (itemId in snapshotIds) {
        val currentItem = _uiState.value.fileQueue.firstOrNull { it.id == itemId } ?: continue
        val s = _uiState.value.strings
        updateFileItem(itemId) {
          it.copy(
            resultFile = null,
            resultName = null,
            resultMime = null,
            isError = false,
            statusMessage = if (decrypt) s.statusDecrypting else s.statusEncrypting,
          )
        }
        try {
          val latestState = _uiState.value
          val opRes =
            withContext(Dispatchers.IO) {
              if (decrypt) {
                FileCryptoEngine.decryptQueuedItem(
                  context = appContext,
                  item = currentItem,
                  workDir = workDir,
                  mode = latestState.mode,
                  keyInput = latestState.keyInput,
                  rsaPriv = latestState.rsaPrivateKey,
                )
              } else {
                FileCryptoEngine.encryptQueuedItem(
                  context = appContext,
                  item = currentItem,
                  workDir = workDir,
                  mode = latestState.mode,
                  keyInput = latestState.keyInput,
                  rsaPub = latestState.rsaPublicKey,
                  alien = latestState.alienScript,
                  compress = latestState.compressFirst,
                )
              }
            }
          okCount++
          val curStrings = _uiState.value.strings
          val doneMsg =
            if (decrypt) curStrings.fileDecryptedTag
            else StringsRepo.fmt(curStrings.fileEncryptedSize, "sz" to FileCryptoEngine.formatSize(opRes.outputSize))
          updateFileItem(itemId) {
            it.copy(
              resultFile = opRes.outputFile,
              resultName = opRes.outputName,
              resultMime = opRes.mimeType,
              resultSize = opRes.outputSize,
              isError = false,
              statusMessage = doneMsg,
            )
          }
          if (_uiState.value.autoSave) {
            withContext(Dispatchers.IO) {
              FileSaver.saveFileToDownloads(appContext, opRes.outputFile, opRes.outputName, opRes.mimeType)
            }
          }
        } catch (e: CryptoException) {
          val errStrings = _uiState.value.strings
          updateFileItem(itemId) {
            it.copy(isError = true, statusMessage = errStrings.errorFor(e.errorKey))
          }
        } catch (e: Exception) {
          val errStrings = _uiState.value.strings
          updateFileItem(itemId) {
            it.copy(isError = true, statusMessage = errStrings.failedPrefix + (e.message ?: "Error"))
          }
        }
      }
      setStatusRes(if (okCount > 0) StatusTone.OK else StatusTone.ERROR) { st, lang ->
        StringsRepo.fmt(
          if (decrypt) st.filesResultDec else st.filesResultEnc,
          "ok" to StringsRepo.locNum(okCount, lang),
          "total" to StringsRepo.locNum(total, lang),
        )
      }
    }
  }

  private fun updateFileItem(id: String, transform: (QueuedFileItem) -> QueuedFileItem) {
    _uiState.update { cur ->
      cur.copy(fileQueue = cur.fileQueue.map { if (it.id == id) transform(it) else it })
    }
  }

  private fun enqueuePendingSaves(requests: List<PendingSaveRequest>) {
    if (requests.isEmpty()) return
    val hasActive = _uiState.value.pendingSave != null
    if (!hasActive) {
      _uiState.update { it.copy(pendingSave = requests.first()) }
      for (i in 1 until requests.size) {
        pendingSaveQueue.addLast(requests[i])
      }
    } else {
      for (req in requests) {
        pendingSaveQueue.addLast(req)
      }
    }
  }

  fun requestSaveSingleFile(item: QueuedFileItem) {
    notifyInteraction()
    val file = item.resultFile ?: return
    val name = item.resultName ?: item.displayName
    val mime = item.resultMime ?: "application/octet-stream"
    enqueuePendingSaves(listOf(PendingSaveRequest(name, mime, sourceFile = file)))
  }

  fun saveAllFilesToDownloads() {
    notifyInteraction()
    val ready = _uiState.value.fileQueue.filter { it.resultFile != null && it.resultName != null }
    if (ready.isEmpty()) {
      showToastRes(true) { st, _ -> st.toastNothingSaveYet }
      return
    }
    viewModelScope.launch(Dispatchers.IO) {
      var savedCount = 0
      val failedFallbacks = ArrayList<PendingSaveRequest>()
      for (item in ready) {
        val f = item.resultFile ?: continue
        val nm = item.resultName ?: continue
        val mm = item.resultMime ?: "application/octet-stream"
        if (FileSaver.saveFileToDownloads(appContext, f, nm, mm)) {
          savedCount++
        } else {
          failedFallbacks.add(PendingSaveRequest(nm, mm, sourceFile = f))
        }
      }
      withContext(Dispatchers.Main) {
        if (failedFallbacks.isEmpty() && savedCount > 0) {
          val label = ready.last().resultName ?: ""
          showToastRes { st, _ -> StringsRepo.fmt(st.savedToDownloads, "name" to label) }
        } else {
          enqueuePendingSaves(failedFallbacks)
        }
      }
    }
  }

  fun shareProcessedFile(item: QueuedFileItem) {
    notifyInteraction()
    val file = item.resultFile ?: return
    val mime = item.resultMime ?: "application/octet-stream"
    if (!FileSaver.shareFile(appContext, file, mime)) {
      showToastRes(true) { st, _ -> st.toastShareFailed }
    }
  }

  fun fallbackSavePendingToDownloads() {
    val req = _uiState.value.pendingSave
    val nextReq = pendingSaveQueue.removeFirstOrNull()
    _uiState.update { it.copy(pendingSave = nextReq) }
    if (req == null) return
    viewModelScope.launch(Dispatchers.IO) {
      val ok =
        try {
          val tmpFile =
            if (req.sourceFile != null) {
              req.sourceFile
            } else if (req.textContent != null) {
              File(workDir, req.fileName).apply { writeText(req.textContent, StandardCharsets.UTF_8) }
            } else {
              null
            }
          tmpFile != null && FileSaver.saveFileToDownloads(appContext, tmpFile, req.fileName, req.mimeType)
        } catch (_: Exception) {
          false
        }
      withContext(Dispatchers.Main) {
        if (ok) {
          showToastRes { st, _ -> StringsRepo.fmt(st.savedToDownloads, "name" to req.fileName) }
        } else {
          showToastRes(true) { st, _ -> st.toastSaveFailed }
        }
      }
    }
  }

  fun completePendingSave(uri: Uri?) {
    val req = _uiState.value.pendingSave
    val nextReq = pendingSaveQueue.removeFirstOrNull()
    _uiState.update { it.copy(pendingSave = nextReq) }
    if (req == null || uri == null) return
    viewModelScope.launch(Dispatchers.IO) {
      val ok =
        when {
          req.textContent != null -> FileSaver.writeTextToUri(appContext, req.textContent, uri)
          req.sourceFile != null -> FileSaver.writeFileToUri(appContext, req.sourceFile, uri)
          else -> false
        }
      withContext(Dispatchers.Main) {
        if (ok) {
          showToastRes { st, _ -> StringsRepo.fmt(st.savedToDownloads, "name" to req.fileName) }
        } else {
          showToastRes(true) { st, _ -> st.toastSaveFailed }
        }
      }
    }
  }

  // ---------------- Clipboard Helpers ----------------

  fun copyText(text: String) {
    notifyInteraction()
    if (text.isEmpty()) {
      showToastRes { st, _ -> st.toastNothingCopy }
      return
    }
    val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Alien Encryption", text))
    showToastRes { st, _ -> st.toastCopied }
  }

  fun pasteInto(target: String) {
    notifyInteraction()
    val text = readClipboard() ?: return
    when (target) {
      "pub" -> onPubPemChange(text)
      "priv" -> onPrivPemChange(text)
      "inp" -> onMessageInputChange(text)
      "kr" -> onKxReplyInChange(text)
      "kt" -> onKxOfferInChange(text)
    }
    showToast(_uiState.value.strings.toastPasted)
  }

  private fun readClipboard(): String? {
    val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = cm.primaryClip
    val item = if (clip != null && clip.itemCount > 0) clip.getItemAt(0) else null
    val text = item?.coerceToText(appContext)?.toString()
    if (text.isNullOrEmpty()) {
      showToast(_uiState.value.strings.toastClipboardEmpty, true)
      return null
    }
    return text
  }
}
