package com.daniyal.alienencryption.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daniyal.alienencryption.crypto.AlienCodec
import com.daniyal.alienencryption.crypto.EncryptionMode
import com.daniyal.alienencryption.crypto.FileCryptoEngine
import com.daniyal.alienencryption.crypto.QueuedFileItem
import com.daniyal.alienencryption.i18n.StringsRepo
import com.daniyal.alienencryption.ui.AlienUiState
import com.daniyal.alienencryption.ui.MainViewModel
import com.daniyal.alienencryption.ui.MobileTab
import com.daniyal.alienencryption.ui.StatusTone
import com.daniyal.alienencryption.ui.components.ActiveKeyBanner
import com.daniyal.alienencryption.ui.components.AlienButton
import com.daniyal.alienencryption.ui.components.AlienField
import com.daniyal.alienencryption.ui.components.AlienSegmentedTabs
import com.daniyal.alienencryption.ui.components.AlienSwitchRow
import com.daniyal.alienencryption.ui.components.AlienTextLinkButton
import com.daniyal.alienencryption.ui.components.DashedFileZone
import com.daniyal.alienencryption.ui.components.SegTabItem
import com.daniyal.alienencryption.ui.theme.AlienGlyphFontFamily
import com.daniyal.alienencryption.ui.theme.JetBrainsMonoFontFamily
import com.daniyal.alienencryption.ui.theme.LocalAlienColors
import com.daniyal.alienencryption.ui.theme.VazirmatnFontFamily

@Composable
private fun activeKeyStatus(state: AlienUiState): Pair<String, Boolean> {
  val s = state.strings
  return if (state.mode == EncryptionMode.RSA) {
    val hasPub = state.rsaPublicKey != null
    val hasPriv = state.rsaPrivateKey != null
    when {
      hasPub && hasPriv -> s.keyReadyRsaBoth to true
      hasPub -> s.keyReadyRsaEnc to true
      hasPriv -> s.keyReadyRsaDec to true
      else -> s.keyTapToSet to false
    }
  } else {
    val k = state.keyInput.trim()
    when {
      k.isEmpty() -> s.keyTapToSet to false
      AlienCodec.isHexKey(k) -> s.keyReadyHex to true
      else -> s.keyReadyPassphrase to true
    }
  }
}

@Composable
fun MessageSection(
  state: AlienUiState,
  vm: MainViewModel,
  reducedMotion: Boolean,
  onPickFiles: () -> Unit,
) {
  val (bannerLabel, bannerReady) = activeKeyStatus(state)

  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    ActiveKeyBanner(
      statusLabel = bannerLabel,
      isReady = bannerReady,
      onClick = { vm.setQuickKeySheetOpen(true) },
    )

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
      val wide = maxWidth >= 800.dp
      if (wide) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            MessageInputCard(state, vm, onPickFiles, modifier = Modifier.weight(1f))
            ResultOutputCard(state, vm, modifier = Modifier.weight(1f))
          }
          MessageActionsSection(state, vm, reducedMotion)
        }
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
          MessageInputCard(state, vm, onPickFiles)
          MessagePrimaryBar(state, vm, reducedMotion)
          ResultOutputCard(state, vm)
          MessageOptionsCard(state, vm)
        }
      }
    }
  }
}

@Composable
private fun MessageInputCard(
  state: AlienUiState,
  vm: MainViewModel,
  onPickFiles: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val c = LocalAlienColors.current
  val s = state.strings
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = c.sf,
    border = BorderStroke(1.dp, c.ln),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = s.messageLabel,
          color = c.tx,
          fontFamily = VazirmatnFontFamily,
          fontWeight = FontWeight.SemiBold,
          fontSize = 14.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          AlienButton(
            text = s.addFiles,
            onClick = {
              vm.selectMobileTab(MobileTab.FILES)
              onPickFiles()
            },
            compact = true,
            tag = "msg_add_files_button",
          )
          AlienButton(text = s.paste, onClick = { vm.pasteInto("inp") }, compact = true, tag = "msg_paste_button")
        }
      }
      Spacer(Modifier.height(10.dp))
      AlienField(
        value = state.messageInput,
        onValueChange = vm::onMessageInputChange,
        placeholder = s.msgPlaceholder,
        maxLines = 10,
        fontFamily = if (AlienCodec.isG(state.messageInput)) AlienGlyphFontFamily else VazirmatnFontFamily,
        fontSizeSp = if (AlienCodec.isG(state.messageInput)) 18 else 16,
        minHeight = 136.dp,
        tag = "message_input_field",
      )
      Spacer(Modifier.height(8.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = StringsRepo.locNum(state.messageInput.length, state.lang) + s.charSuffix,
          color = c.mu,
          fontFamily = VazirmatnFontFamily,
          fontSize = 12.sp,
        )
        Text(
          text = s.ctrlEnterHint,
          color = c.mu,
          fontFamily = VazirmatnFontFamily,
          fontSize = 12.sp,
        )
      }
    }
  }
}

@Composable
private fun MessagePrimaryBar(
  state: AlienUiState,
  vm: MainViewModel,
  reducedMotion: Boolean,
) {
  val s = state.strings
  val decryptPrimary = state.inputLooksLikeCipher
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      AlienButton(
        text = s.encryptBtn,
        onClick = { vm.encryptMessage(reducedMotion) },
        primary = !decryptPrimary,
        enabled = !state.busy,
        modifier = Modifier.weight(1f),
        tag = "encrypt_button",
      )
      AlienButton(
        text = s.decryptBtn,
        onClick = vm::decryptMessage,
        primary = decryptPrimary,
        enabled = !state.busy,
        modifier = Modifier.weight(1f),
        tag = "decrypt_button",
      )
    }
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      AlienButton(
        text = s.swapBtn,
        onClick = vm::swapMessageAndResult,
        compact = true,
        enabled = !state.busy,
        modifier = Modifier.weight(1f),
        tag = "swap_button",
      )
      AlienButton(
        text = s.clearBtn,
        onClick = vm::clearMessageAndResult,
        compact = true,
        enabled = !state.busy,
        modifier = Modifier.weight(1f),
        tag = "clear_button",
      )
    }
  }
}

@Composable
private fun MessageOptionsCard(
  state: AlienUiState,
  vm: MainViewModel,
) {
  val c = LocalAlienColors.current
  val s = state.strings
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = c.sf,
    border = BorderStroke(1.dp, c.ln),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
      AlienSwitchRow(
        checked = state.alienScript,
        onCheckedChange = { vm.setAlienScript(it) },
        title = s.alienScriptTitle,
        description = s.alienScriptDesc,
        tag = "alien_script_switch",
      )
      HorizontalDivider(color = c.ln.copy(alpha = 0.6f), thickness = 1.dp)
      AlienSwitchRow(
        checked = state.copyAfterEncrypt,
        onCheckedChange = vm::setCopyAfterEncrypt,
        title = s.copyAfterTitle,
        description = s.copyAfterDesc,
        tag = "copy_after_switch",
      )
      HorizontalDivider(color = c.ln.copy(alpha = 0.6f), thickness = 1.dp)
      AlienSwitchRow(
        checked = state.autoClearIdle,
        onCheckedChange = vm::setAutoClearIdle,
        title = s.autoClearTitle,
        description = s.autoClearDesc,
        tag = "auto_clear_switch",
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessageActionsSection(
  state: AlienUiState,
  vm: MainViewModel,
  reducedMotion: Boolean,
) {
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    MessagePrimaryBar(state, vm, reducedMotion)
    MessageOptionsCard(state, vm)
  }
}

@Composable
private fun ResultOutputCard(
  state: AlienUiState,
  vm: MainViewModel,
  modifier: Modifier = Modifier,
) {
  val c = LocalAlienColors.current
  val s = state.strings
  val isAlienOutput = state.resultIsCipher && AlienCodec.isG(state.displayedResult)
  val outputFont =
    when {
      !state.resultIsCipher -> VazirmatnFontFamily
      isAlienOutput -> AlienGlyphFontFamily
      else -> JetBrainsMonoFontFamily
    }
  val outputSize =
    when {
      !state.resultIsCipher -> 16
      isAlienOutput -> 20
      else -> 15
    }
  val statusColor =
    when (state.statusTone) {
      StatusTone.OK -> c.ok
      StatusTone.ERROR -> c.er
      StatusTone.NEUTRAL -> c.mu
    }

  val resultBorderColor by animateColorAsState(
    targetValue = if (state.resultOutput.isNotEmpty()) c.sg else c.ln,
    animationSpec = tween(180),
    label = "result_card_border",
  )

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = c.sf,
    border = BorderStroke(1.dp, resultBorderColor),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Text(
        text = s.resultLabel,
        color = c.tx,
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
      )
      Spacer(Modifier.height(10.dp))
      AlienField(
        value = state.displayedResult,
        onValueChange = {},
        placeholder = s.resultPlaceholder,
        readOnly = true,
        maxLines = 10,
        fontFamily = outputFont,
        fontSizeSp = outputSize,
        letterSpacingSp = if (isAlienOutput) 0.6f else 0f,
        textColor = c.sg,
        borderColorOverride = c.sg,
        minHeight = 136.dp,
        tag = "result_output_field",
      )
      Spacer(Modifier.height(8.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text =
            if (state.resultOutput.isNotEmpty()) {
              StringsRepo.locNum(state.resultOutput.length, state.lang) + s.charSuffix
            } else {
              ""
            },
          color = c.mu,
          fontFamily = VazirmatnFontFamily,
          fontSize = 12.sp,
        )
        Text(
          text = state.statusText,
          color = statusColor,
          fontFamily = VazirmatnFontFamily,
          fontSize = 12.sp,
          modifier = Modifier.testTag("status_text"),
        )
      }
      Spacer(Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AlienButton(
          text = s.copy,
          onClick = { vm.copyText(state.resultOutput) },
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "copy_out_button",
        )
        AlienButton(
          text = s.share,
          onClick = vm::shareResult,
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "share_out_button",
        )
        AlienButton(
          text = s.saveTxt,
          onClick = vm::requestSaveResultTxt,
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "save_txt_button",
        )
      }
    }
  }
}

@Composable
fun FilesSection(
  state: AlienUiState,
  vm: MainViewModel,
  onPickFiles: () -> Unit,
  onPickFolder: () -> Unit,
) {
  val c = LocalAlienColors.current
  val s = state.strings
  val decryptPrimary = state.filesLookLikeDecrypt
  val (bannerLabel, bannerReady) = activeKeyStatus(state)

  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    ActiveKeyBanner(
      statusLabel = bannerLabel,
      isReady = bannerReady,
      onClick = { vm.setQuickKeySheetOpen(true) },
    )

    Surface(
      shape = RoundedCornerShape(16.dp),
      color = c.sf,
      border = BorderStroke(1.dp, c.ln),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(14.dp)) {
        Text(
          text = s.outputFormatLabel,
          color = c.tx,
          fontFamily = VazirmatnFontFamily,
          fontWeight = FontWeight.SemiBold,
          fontSize = 14.sp,
        )
        Spacer(Modifier.height(8.dp))
        AlienSegmentedTabs(
          items =
            listOf(
              SegTabItem(true, "👽 ${s.fmtAlienLabel}", ".enc.alien", "fmt_alien_tab"),
              SegTabItem(false, "📦 ${s.fmtBinaryLabel}", ".enc", "fmt_binary_tab"),
            ),
          selectedId = state.alienScript,
          onSelect = { vm.setAlienScript(it) },
          compactStack = true,
          modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(12.dp))
        DashedFileZone(
          title = s.dznTitle,
          subtitle = s.dznSub,
          onClick = onPickFiles,
        )

        Spacer(Modifier.height(10.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          AlienButton(
            text = s.addFiles,
            onClick = onPickFiles,
            compact = true,
            modifier = Modifier.weight(1f),
            tag = "fz_add_files_button",
          )
          AlienButton(
            text = s.addFolder,
            onClick = onPickFolder,
            compact = true,
            modifier = Modifier.weight(1f),
            tag = "fz_add_folder_button",
          )
        }
      }
    }

    AnimatedVisibility(
      visible = state.fileQueue.isNotEmpty(),
      enter = fadeIn(tween(180)) + expandVertically(tween(200)),
      exit = fadeOut(tween(130)) + shrinkVertically(tween(150)),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        state.fileQueue.forEach { item ->
          QueuedFileRow(item = item, state = state, vm = vm)
        }
      }
    }

    Surface(
      shape = RoundedCornerShape(16.dp),
      color = c.sf,
      border = BorderStroke(1.dp, c.ln),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
        AlienSwitchRow(
          checked = state.compressFirst,
          onCheckedChange = vm::setCompressFirst,
          title = s.compressTitle,
          description = s.compressDesc,
          tag = "compress_first_switch",
        )
        HorizontalDivider(color = c.ln.copy(alpha = 0.6f), thickness = 1.dp)
        AlienSwitchRow(
          checked = state.autoSave,
          onCheckedChange = vm::setAutoSave,
          title = s.autosaveTitle,
          description = s.autosaveDesc,
          tag = "autosave_switch",
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      AlienButton(
        text = s.encryptFiles,
        onClick = { vm.runFiles(decrypt = false) },
        primary = !decryptPrimary,
        enabled = !state.busy,
        modifier = Modifier.weight(1f),
        tag = "encrypt_files_button",
      )
      AlienButton(
        text = s.decryptFiles,
        onClick = { vm.runFiles(decrypt = true) },
        primary = decryptPrimary,
        enabled = !state.busy,
        modifier = Modifier.weight(1f),
        tag = "decrypt_files_button",
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      AlienButton(
        text = s.saveAll,
        onClick = vm::saveAllFilesToDownloads,
        compact = true,
        enabled = !state.busy,
        modifier = Modifier.weight(1f),
        tag = "save_all_files_button",
      )
      AlienTextLinkButton(
        text = s.clearList,
        onClick = vm::clearFileList,
        enabled = !state.busy,
        tag = "clear_file_list_button",
      )
    }

    AnimatedVisibility(
      visible = state.statusText.isNotEmpty(),
      enter = fadeIn(tween(150)),
      exit = fadeOut(tween(120)),
    ) {
      val statusColor =
        when (state.statusTone) {
          StatusTone.OK -> c.ok
          StatusTone.ERROR -> c.er
          StatusTone.NEUTRAL -> c.mu
        }
      Text(
        text = state.statusText,
        color = statusColor,
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
      )
    }

    Text(
      text =
        buildAnnotatedString {
          append(s.fzHintBefore)
          withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = c.tx)) { append(s.fzHintBold1) }
          append(s.fzHintMid1)
          withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = c.tx)) { append(s.fzHintBold2) }
          append(s.fzHintMid2)
          withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = c.tx)) { append(s.fzHintBold3) }
          append(s.fzHintAfter)
        },
      color = c.mu,
      fontFamily = VazirmatnFontFamily,
      fontSize = 12.sp,
      lineHeight = 17.sp,
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QueuedFileRow(
  item: QueuedFileItem,
  state: AlienUiState,
  vm: MainViewModel,
) {
  val c = LocalAlienColors.current
  val s = state.strings
  val displayName = item.resultName ?: item.baseName ?: item.displayName
  val icon =
    if (item.folderEntries != null && item.resultFile == null) {
      "📂"
    } else {
      fileEmojiFor(displayName)
    }
  val extSuffix = if (state.alienScript) ".enc.alien" else ".enc"
  val defaultMsg =
    if (displayName.endsWith(".enc") || displayName.endsWith(".alien")) {
      s.readyToDecrypt
    } else {
      StringsRepo.fmt(s.readyArrow, "name" to (displayName + extSuffix))
    }
  val dirCountPart =
    if (item.folderEntries != null) {
      StringsRepo.fmt(s.filesCountSuffix, "n" to StringsRepo.locNum(item.folderEntries.size, state.lang))
    } else {
      ""
    }
  val metaText =
    FileCryptoEngine.formatSize(item.size) +
      dirCountPart +
      " · " +
      (item.statusMessage ?: defaultMsg)

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = c.sf,
    border = BorderStroke(1.dp, c.ln),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(text = icon, fontSize = 22.sp)
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = displayName,
            color = c.tx,
            fontFamily = VazirmatnFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = metaText,
            color = if (item.isError) c.er else c.mu,
            fontFamily = VazirmatnFontFamily,
            fontSize = 12.sp,
            lineHeight = 16.sp,
          )
        }
        AlienTextLinkButton(
          text = "✕",
          onClick = { vm.removeFileItem(item.id) },
        )
      }
      if (item.resultFile != null) {
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          AlienButton(
            text = s.save,
            onClick = { vm.requestSaveSingleFile(item) },
            compact = true,
            modifier = Modifier.weight(1f),
          )
          AlienButton(
            text = s.share,
            onClick = { vm.shareProcessedFile(item) },
            compact = true,
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

private fun fileEmojiFor(name: String): String {
  val ext = name.substringAfterLast('.', "").lowercase()
  return when {
    ext in setOf("png", "jpg", "jpeg", "gif", "webp", "svg", "bmp", "heic", "avif", "ico", "tif", "tiff") -> "🖼️"
    ext in setOf("mp4", "mov", "mkv", "avi", "webm", "m4v") -> "🎞️"
    ext in setOf("mp3", "wav", "flac", "ogg", "m4a", "aac") -> "🎵"
    ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz") -> "🗜️"
    ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "rtf", "odt", "csv") -> "📄"
    ext in setOf("enc", "alien") -> "🔒"
    else -> "📁"
  }
}
