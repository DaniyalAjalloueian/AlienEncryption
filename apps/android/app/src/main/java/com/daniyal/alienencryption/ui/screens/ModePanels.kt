package com.daniyal.alienencryption.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daniyal.alienencryption.crypto.AlienCodec
import com.daniyal.alienencryption.crypto.EncryptionMode
import com.daniyal.alienencryption.crypto.PasswordVaultEntry
import com.daniyal.alienencryption.crypto.VaultEntryKind
import com.daniyal.alienencryption.i18n.AlienStrings
import com.daniyal.alienencryption.i18n.StringsRepo
import com.daniyal.alienencryption.ui.AlienUiState
import com.daniyal.alienencryption.ui.KxProtocol
import com.daniyal.alienencryption.ui.MainViewModel
import com.daniyal.alienencryption.ui.QrTarget
import com.daniyal.alienencryption.ui.StatusTone
import com.daniyal.alienencryption.ui.components.AlienButton
import com.daniyal.alienencryption.ui.components.AlienField
import com.daniyal.alienencryption.ui.components.AlienSegmentedTabs
import com.daniyal.alienencryption.ui.components.AlienSwitchRow
import com.daniyal.alienencryption.ui.components.AlienTextLinkButton
import com.daniyal.alienencryption.ui.components.KeyStatusPill
import com.daniyal.alienencryption.ui.components.SegTabItem
import com.daniyal.alienencryption.ui.theme.AlienGlyphFontFamily
import com.daniyal.alienencryption.ui.theme.JetBrainsMonoFontFamily
import com.daniyal.alienencryption.ui.theme.LocalAlienColors
import com.daniyal.alienencryption.ui.theme.VazirmatnFontFamily

@Composable
fun KeysTabScreen(
  state: AlienUiState,
  vm: MainViewModel,
  onPickPem: () -> Unit,
) {
  val s = state.strings
  val selectedKeyMode = if (state.mode == EncryptionMode.RSA) EncryptionMode.RSA else EncryptionMode.AES

  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    AlienSegmentedTabs(
      items =
        listOf(
          SegTabItem(EncryptionMode.AES, s.tabPass, "AES-256", "tab_aes"),
          SegTabItem(EncryptionMode.RSA, s.tabKeyPair, "RSA-2048", "tab_rsa"),
        ),
      selectedId = selectedKeyMode,
      onSelect = vm::setMode,
      compactStack = true,
      modifier = Modifier.fillMaxWidth(),
    )

    AnimatedContent(
      targetState = selectedKeyMode,
      transitionSpec = {
        fadeIn(tween(180)) togetherWith fadeOut(tween(120))
      },
      label = "keys_submode_transition",
    ) { mode ->
      if (mode == EncryptionMode.AES) {
        PassphrasePanel(state, vm)
      } else {
        KeyPairPanel(state, vm, onPickPem)
      }
    }

    PasswordVaultCard(state = state, vm = vm)

    FingerprintUnlockCard(state = state, vm = vm)

    AnimatedVisibility(
      visible = state.statusText.isNotEmpty(),
      enter = fadeIn(tween(150)),
      exit = fadeOut(tween(120)),
    ) {
      val c = LocalAlienColors.current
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
  }
}

@Composable
fun PassphrasePanel(
  state: AlienUiState,
  vm: MainViewModel,
) {
  val c = LocalAlienColors.current
  val s = state.strings
  val trimmedKey = state.keyInput.trim()
  val isShortPass = trimmedKey.isNotEmpty() && !AlienCodec.isHexKey(trimmedKey) && trimmedKey.length < 10
  val hintText =
    when {
      trimmedKey.isEmpty() -> s.hintEmpty
      AlienCodec.isHexKey(trimmedKey) -> s.hintHex
      trimmedKey.length < 10 -> s.hintShort
      else -> s.hintStretched
    }

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = c.sf,
    border = BorderStroke(1.dp, c.ln),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Text(
        text = s.secretKeyLabel,
        color = c.tx,
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
      )
      Spacer(Modifier.height(8.dp))
      AlienField(
        value = state.keyInput,
        onValueChange = vm::onKeyInputChange,
        placeholder = s.keyPlaceholder,
        singleLine = true,
        masked = !state.keyVisible,
        fontFamily = JetBrainsMonoFontFamily,
        tag = "secret_key_input",
      )
      Spacer(Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AlienButton(
          text = if (state.keyVisible) s.hide else s.show,
          onClick = vm::toggleKeyVisible,
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "toggle_key_eye_button",
        )
        AlienButton(
          text = s.paste,
          onClick = vm::pasteKey,
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "paste_key_button",
        )
      }
      Spacer(Modifier.height(8.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AlienButton(
          text = s.randomKey,
          onClick = vm::generateRandomKey,
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "random_key_button",
        )
        AlienButton(
          text = s.copy,
          onClick = vm::copyKey,
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "copy_key_button",
        )
      }
      Spacer(Modifier.height(8.dp))
      Text(
        text = hintText,
        color = if (isShortPass) c.er else c.mu,
        fontFamily = VazirmatnFontFamily,
        fontSize = 13.sp,
        lineHeight = 18.sp,
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PasswordVaultCard(
  state: AlienUiState,
  vm: MainViewModel,
) {
  val c = LocalAlienColors.current
  val s = state.strings
  val hasVault = state.vaultCipher != null
  val hasLegacy = state.legacyMasterKey != null
  val masterStatus =
    when {
      state.vaultUnlocked ->
        StringsRepo.fmt(s.vaultUnlockedCount, "n" to StringsRepo.locNum(state.vaultEntries.size, state.lang))
      hasVault -> s.vaultLockedSummary
      hasLegacy -> s.masterUnlocked
      else -> s.masterNone
    }

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = c.sf,
    border = BorderStroke(1.dp, c.ln),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Text(
        text = s.vaultTitleSection,
        color = c.tx,
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
      )
      Spacer(Modifier.height(4.dp))
      Text(
        text = masterStatus,
        color = c.mu,
        fontFamily = VazirmatnFontFamily,
        fontSize = 13.sp,
        lineHeight = 18.sp,
      )
      Spacer(Modifier.height(8.dp))
      HorizontalDivider(color = c.ln, thickness = 1.dp)
      Spacer(Modifier.height(6.dp))
      if (hasVault && !state.vaultUnlocked && state.pwVaultBioEnabled) {
        AlienButton(
          text = s.bioUnlockBtn,
          onClick = { vm.unlockPasswordVaultWithBiometric(autoFillFirst = false) },
          primary = true,
          compact = true,
          enabled = !state.busy,
          modifier = Modifier.fillMaxWidth(),
          tag = "master_bio_unlock_button",
        )
        Spacer(Modifier.height(8.dp))
      }
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        AlienTextLinkButton(
          text = s.vaultAddEntryBtn,
          onClick = vm::openAddVaultEntryDialog,
          enabled = !state.busy,
          tag = "vault_add_entry_button",
        )
        AlienTextLinkButton(
          text = s.masterSaveBtn,
          onClick = vm::onSaveMasterClick,
          enabled = !state.busy,
          tag = "master_save_button",
        )
        if (hasVault && !state.vaultUnlocked) {
          AlienTextLinkButton(
            text = s.vaultUnlockBtn,
            onClick = { vm.onUseMasterClick(autoFillFirst = false) },
            enabled = !state.busy,
            tag = "master_use_button",
          )
        }
        if (state.vaultUnlocked) {
          AlienTextLinkButton(
            text = s.vaultLockBtn,
            onClick = vm::lockPasswordVault,
            enabled = !state.busy,
            tag = "vault_lock_button",
          )
          AlienTextLinkButton(
            text = s.pwVaultChangePwBtn,
            onClick = vm::openPasswordVaultChangePassword,
            enabled = !state.busy,
            tag = "pw_vault_change_pw_button",
          )
        }
        if (hasLegacy) {
          AlienTextLinkButton(
            text = s.masterLockBtn,
            onClick = vm::onLockLegacyMasterClick,
            enabled = !state.busy,
            tag = "master_lock_button",
          )
        }
        if (hasVault || hasLegacy) {
          AlienTextLinkButton(
            text = s.masterForgetBtn,
            onClick = vm::onForgetMasterClick,
            enabled = !state.busy,
            tag = "master_forget_button",
          )
        }
      }

      AnimatedVisibility(
        visible = state.vaultUnlocked,
        enter = fadeIn(tween(180)) + expandVertically(tween(200)),
        exit = fadeOut(tween(130)) + shrinkVertically(tween(150)),
      ) {
        Column {
          Spacer(Modifier.height(10.dp))
          if (state.vaultEntries.isEmpty()) {
            Text(
              text = s.vaultEntryEmpty,
              color = c.mu,
              fontFamily = VazirmatnFontFamily,
              fontSize = 13.sp,
              lineHeight = 18.sp,
            )
          } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              state.vaultEntries.forEachIndexed { idx, entry ->
                val copyPayload =
                  if (entry.kind == VaultEntryKind.RSA_KEYPAIR) {
                    listOfNotNull(
                      entry.rsaPublicPem.takeIf { it.isNotBlank() },
                      entry.rsaPrivatePem.takeIf { it.isNotBlank() },
                    ).joinToString("\n\n")
                  } else {
                    entry.secret
                  }
                PasswordVaultEntryCard(
                  entry = entry,
                  index = idx,
                  strings = s,
                  onUse = { vm.useVaultEntry(entry) },
                  onCopy = { vm.copyText(copyPayload) },
                  onDelete = { vm.deleteVaultEntry(entry) },
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun FingerprintUnlockCard(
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
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier
              .size(36.dp)
              .clip(CircleShape)
              .background(c.ac.copy(alpha = 0.14f)),
        ) {
          Icon(
            imageVector = Icons.Rounded.Fingerprint,
            contentDescription = s.bioSectionTitle,
            tint = c.ac,
            modifier = Modifier.size(22.dp),
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = s.bioSectionTitle,
            color = c.tx,
            fontFamily = VazirmatnFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
          )
          Text(
            text = s.bioSectionDesc,
            color = c.mu,
            fontFamily = VazirmatnFontFamily,
            fontSize = 12.sp,
            lineHeight = 16.sp,
          )
        }
      }

      Spacer(Modifier.height(10.dp))
      HorizontalDivider(color = c.ln, thickness = 1.dp)
      Spacer(Modifier.height(6.dp))

      AlienSwitchRow(
        checked = state.appLockBioEnabled,
        onCheckedChange = vm::onToggleAppLockBiometric,
        title = s.bioAppLockTitle,
        description = s.bioAppLockDesc,
        tag = "app_lock_bio_switch",
      )
      if (state.appLockBioEnabled) {
        Spacer(Modifier.height(4.dp))
        AlienButton(
          text = s.bioLockAppBtn,
          onClick = vm::lockAppNow,
          compact = true,
          enabled = !state.busy,
          modifier = Modifier.fillMaxWidth(),
          tag = "lock_app_now_button",
        )
        Spacer(Modifier.height(4.dp))
      }

      AlienSwitchRow(
        checked = state.pwVaultBioEnabled,
        onCheckedChange = vm::onTogglePwVaultBiometric,
        title = s.bioPwVaultTitle,
        description = s.bioPwVaultDesc,
        tag = "pw_vault_bio_switch",
      )

      AlienSwitchRow(
        checked = state.mediaVaultBioEnabled,
        onCheckedChange = vm::onToggleMediaVaultBiometric,
        title = s.bioMediaVaultTitle,
        description = s.bioMediaVaultDesc,
        tag = "keys_media_vault_bio_switch",
      )
    }
  }
}

@Composable
private fun PasswordVaultEntryCard(
  entry: PasswordVaultEntry,
  index: Int,
  strings: AlienStrings,
  onUse: () -> Unit,
  onCopy: () -> Unit,
  onDelete: () -> Unit,
) {
  val c = LocalAlienColors.current
  var revealed by remember(entry.id) { mutableStateOf(false) }
  val isRsa = entry.kind == VaultEntryKind.RSA_KEYPAIR

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = c.fd,
    border = BorderStroke(1.dp, c.ln),
    modifier = Modifier.fillMaxWidth().testTag("vault_entry_card_$index"),
  ) {
    Column(modifier = Modifier.padding(12.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = entry.label,
              color = c.tx,
              fontFamily = VazirmatnFontFamily,
              fontWeight = FontWeight.SemiBold,
              fontSize = 14.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            if (isRsa) {
              Surface(
                shape = RoundedCornerShape(6.dp),
                color = c.ac.copy(alpha = 0.16f),
              ) {
                Text(
                  text = strings.vaultRsaBadge,
                  color = c.ac,
                  fontFamily = JetBrainsMonoFontFamily,
                  fontWeight = FontWeight.SemiBold,
                  fontSize = 10.sp,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
          }
          if (entry.note.isNotEmpty()) {
            Text(
              text = entry.note,
              color = c.mu,
              fontFamily = VazirmatnFontFamily,
              fontSize = 12.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        IconButton(
          onClick = { revealed = !revealed },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("vault_reveal_entry_$index"),
        ) {
          Icon(
            imageVector = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
            contentDescription = if (revealed) strings.hide else strings.show,
            tint = c.mu,
            modifier = Modifier.size(19.dp),
          )
        }
        IconButton(
          onClick = onDelete,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("vault_delete_entry_$index"),
        ) {
          Icon(
            imageVector = Icons.Outlined.DeleteOutline,
            contentDescription = strings.remove,
            tint = c.er,
            modifier = Modifier.size(19.dp),
          )
        }
      }
      Spacer(Modifier.height(4.dp))
      if (isRsa) {
        val parts =
          buildList {
            if (entry.rsaPublicPem.isNotBlank()) add("✓ ${strings.publicKeyLabel}")
            if (entry.rsaPrivatePem.isNotBlank()) add("✓ ${strings.privateKeyLabel}")
          }.joinToString(" · ")
        val summaryLine =
          if (revealed) {
            listOfNotNull(
              entry.rsaPublicPem.takeIf { it.isNotBlank() }?.lineSequence()?.take(2)?.joinToString(" "),
              entry.rsaPrivatePem.takeIf { it.isNotBlank() }?.lineSequence()?.take(2)?.joinToString(" "),
            ).joinToString(" | ")
          } else {
            parts.ifEmpty { strings.vaultRsaBadge }
          }
        Text(
          text = summaryLine,
          color = c.tx.copy(alpha = 0.9f),
          fontFamily = if (revealed) JetBrainsMonoFontFamily else VazirmatnFontFamily,
          fontSize = 12.sp,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      } else {
        Text(
          text = if (revealed) entry.secret else "•".repeat(entry.secret.length.coerceIn(8, 20)),
          color = c.tx.copy(alpha = 0.9f),
          fontFamily = JetBrainsMonoFontFamily,
          fontSize = 12.sp,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Spacer(Modifier.height(8.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AlienButton(
          text = strings.vaultEntryUseBtn,
          onClick = onUse,
          primary = true,
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "vault_use_entry_$index",
        )
        AlienButton(
          text = strings.copy,
          onClick = onCopy,
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "vault_copy_entry_$index",
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeyPairPanel(
  state: AlienUiState,
  vm: MainViewModel,
  onPickPem: () -> Unit,
) {
  val s = state.strings

  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    AlienButton(
      text = s.genRsaBtn,
      onClick = vm::generateRsaKeys,
      primary = true,
      enabled = !state.busy,
      modifier = Modifier.fillMaxWidth(),
      tag = "generate_rsa_button",
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      AlienButton(
        text = s.importPemBtn,
        onClick = onPickPem,
        compact = true,
        enabled = !state.busy,
        modifier = Modifier.weight(1f),
        tag = "import_pem_button",
      )
      AlienButton(
        text = s.saveKeysBtn,
        onClick = vm::saveRsaKeysToDownloads,
        compact = true,
        enabled = !state.busy,
        modifier = Modifier.weight(1f),
        tag = "save_keys_button",
      )
    }
    AlienButton(
      text = s.rsaSaveToVaultBtn,
      onClick = vm::onSaveRsaToVaultClick,
      compact = true,
      enabled = !state.busy,
      modifier = Modifier.fillMaxWidth(),
      tag = "save_rsa_to_vault_button",
    )

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
      val twoCol = maxWidth >= 780.dp
      if (twoCol) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          PublicKeyCard(state, vm, modifier = Modifier.weight(1f))
          PrivateKeyCard(state, vm, modifier = Modifier.weight(1f))
        }
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
          PublicKeyCard(state, vm)
          PrivateKeyCard(state, vm)
        }
      }
    }
  }
}

@Composable
private fun PublicKeyCard(
  state: AlienUiState,
  vm: MainViewModel,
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
          text = s.publicKeyLabel,
          color = c.tx,
          fontFamily = VazirmatnFontFamily,
          fontWeight = FontWeight.SemiBold,
          fontSize = 14.sp,
        )
        KeyStatusPill(
          status = state.pubStatus,
          notSetLabel = s.pillNotSet,
          invalidLabel = s.pillInvalid,
          readyLabel = s.pillReadyEnc,
        )
      }
      Spacer(Modifier.height(8.dp))
      AlienField(
        value = state.pubPem,
        onValueChange = vm::onPubPemChange,
        placeholder = s.pubPlaceholder,
        maxLines = 8,
        fontFamily = JetBrainsMonoFontFamily,
        fontSizeSp = 13,
        minHeight = 112.dp,
        tag = "public_key_input",
      )
      Spacer(Modifier.height(8.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AlienButton(
          text = s.copy,
          onClick = { vm.copyText(state.pubPem) },
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "copy_pub_button",
        )
        AlienButton(
          text = s.paste,
          onClick = { vm.pasteInto("pub") },
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "paste_pub_button",
        )
      }
      Spacer(Modifier.height(6.dp))
      AlienButton(
        text = s.rsaSavePemBtn,
        onClick = { vm.saveSingleRsaPemToDownloads(isPrivate = false) },
        compact = true,
        enabled = !state.busy,
        modifier = Modifier.fillMaxWidth(),
        tag = "save_pub_pem_button",
      )
      Spacer(Modifier.height(8.dp))
      Text(
        text = s.pubHint,
        color = c.mu,
        fontFamily = VazirmatnFontFamily,
        fontSize = 12.sp,
        lineHeight = 17.sp,
      )
      if (state.pubFingerprint.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        Text(
          text = s.fingerprintPrefix + state.pubFingerprint,
          color = c.tx,
          fontFamily = JetBrainsMonoFontFamily,
          fontSize = 12.sp,
        )
      }
    }
  }
}

@Composable
private fun PrivateKeyCard(
  state: AlienUiState,
  vm: MainViewModel,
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
          text = s.privateKeyLabel,
          color = c.tx,
          fontFamily = VazirmatnFontFamily,
          fontWeight = FontWeight.SemiBold,
          fontSize = 14.sp,
        )
        KeyStatusPill(
          status = state.privStatus,
          notSetLabel = s.pillNotSet,
          invalidLabel = s.pillInvalid,
          readyLabel = s.pillReadyDec,
        )
      }
      Spacer(Modifier.height(8.dp))
      AlienField(
        value = state.privPem,
        onValueChange = vm::onPrivPemChange,
        placeholder = s.privPlaceholder,
        maxLines = 8,
        fontFamily = JetBrainsMonoFontFamily,
        fontSizeSp = 13,
        blurred = !state.privRevealed,
        masked = !state.privRevealed && android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S,
        minHeight = 112.dp,
        tag = "private_key_input",
      )
      Spacer(Modifier.height(8.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AlienButton(
          text = if (state.privRevealed) s.hide else s.reveal,
          onClick = vm::togglePrivRevealed,
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "reveal_priv_button",
        )
        AlienButton(
          text = s.copy,
          onClick = { vm.copyText(state.privPem) },
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "copy_priv_button",
        )
      }
      Spacer(Modifier.height(6.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AlienButton(
          text = s.paste,
          onClick = { vm.pasteInto("priv") },
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "paste_priv_button",
        )
        AlienButton(
          text = s.rsaSavePemBtn,
          onClick = { vm.saveSingleRsaPemToDownloads(isPrivate = true) },
          compact = true,
          enabled = !state.busy,
          modifier = Modifier.weight(1f),
          tag = "save_priv_pem_button",
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeyExchangePanel(
  state: AlienUiState,
  vm: MainViewModel,
  onScanQr: (QrTarget) -> Unit = { vm.openQrScanner(it) },
) {
  val c = LocalAlienColors.current
  val s = state.strings
  var protoMenuOpen by remember { mutableStateOf(false) }
  var mobileStep by rememberSaveable { mutableIntStateOf(0) }

  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = c.sf,
      border = BorderStroke(1.dp, c.ln),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(14.dp)) {
        Text(
          text = s.protocolLabel,
          color = c.tx,
          fontFamily = VazirmatnFontFamily,
          fontWeight = FontWeight.SemiBold,
          fontSize = 14.sp,
        )
        Spacer(Modifier.height(6.dp))
        Box(modifier = Modifier.fillMaxWidth()) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier =
              Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(c.fd)
                .border(1.dp, c.ln, RoundedCornerShape(12.dp))
                .clickable { protoMenuOpen = true }
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("kx_protocol_selector"),
          ) {
            Text(
              text = if (state.kxProtocol == KxProtocol.HYBRID) s.protoHybrid else s.protoClassic,
              color = c.tx,
              fontFamily = VazirmatnFontFamily,
              fontSize = 14.sp,
              modifier = Modifier.weight(1f),
            )
            Icon(
              imageVector = Icons.Filled.ArrowDropDown,
              contentDescription = s.protocolLabel,
              tint = c.mu,
            )
          }
          DropdownMenu(
            expanded = protoMenuOpen,
            onDismissRequest = { protoMenuOpen = false },
            containerColor = c.sf,
          ) {
            DropdownMenuItem(
              text = { Text(s.protoHybrid, color = c.tx, fontFamily = VazirmatnFontFamily) },
              onClick = {
                protoMenuOpen = false
                vm.setKxProtocol(KxProtocol.HYBRID)
              },
            )
            DropdownMenuItem(
              text = { Text(s.protoClassic, color = c.tx, fontFamily = VazirmatnFontFamily) },
              onClick = {
                protoMenuOpen = false
                vm.setKxProtocol(KxProtocol.CLASSIC)
              },
            )
          }
        }

        Spacer(Modifier.height(10.dp))
        AlienSwitchRow(
          checked = state.alienScript,
          onCheckedChange = { vm.setAlienScript(it) },
          title = s.alienGlyphsSwitchTitle,
          description = s.alienGlyphsSwitchDesc,
          tag = "kx_alien_switch",
        )

        Spacer(Modifier.height(6.dp))
        Text(
          text = s.kxIntro,
          color = c.mu,
          fontFamily = VazirmatnFontFamily,
          fontSize = 12.sp,
          lineHeight = 17.sp,
        )
      }
    }

    AnimatedVisibility(
      visible = state.kxSecretReady,
      enter = fadeIn(tween(180)) + expandVertically(tween(200)),
      exit = fadeOut(tween(130)) + shrinkVertically(tween(150)),
    ) {
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = c.sf,
        border = BorderStroke(1.5.dp, c.ok),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(14.dp)) {
          Text(
            text = s.kresTitle,
            color = c.tx,
            fontFamily = VazirmatnFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
          )
          Spacer(Modifier.height(4.dp))
          Text(
            text =
              s.checkCodePrefix +
                state.kxCheckCode +
                "  ·  " +
                if (state.kxResultIsHybrid) s.hybridPQ else s.classicLbl,
            color = c.ok,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 13.sp,
          )
          Spacer(Modifier.height(4.dp))
          Text(
            text = s.kresHint,
            color = c.mu,
            fontFamily = VazirmatnFontFamily,
            fontSize = 12.sp,
            lineHeight = 17.sp,
          )
          Spacer(Modifier.height(10.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AlienButton(
              text = s.useAsKey,
              onClick = vm::kxUseAsKey,
              primary = true,
              compact = true,
              modifier = Modifier.weight(1f),
              tag = "kx_use_as_key_button",
            )
            AlienButton(
              text = s.copySecret,
              onClick = vm::kxCopySecret,
              compact = true,
              modifier = Modifier.weight(1f),
              tag = "kx_copy_secret_button",
            )
          }
        }
      }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
      val twoCol = maxWidth >= 780.dp
      if (twoCol) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          KxStartCard(state, vm, onScanQr, modifier = Modifier.weight(1f))
          KxRespondCard(state, vm, onScanQr, modifier = Modifier.weight(1f))
        }
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          AlienSegmentedTabs(
            items =
              listOf(
                SegTabItem(0, s.card1Title, "", "kx_step_1_tab"),
                SegTabItem(1, s.card2Title, "", "kx_step_2_tab"),
              ),
            selectedId = mobileStep,
            onSelect = { mobileStep = it },
            compactStack = true,
            modifier = Modifier.fillMaxWidth(),
          )
          AnimatedContent(
            targetState = mobileStep,
            transitionSpec = {
              fadeIn(tween(180)) togetherWith fadeOut(tween(120))
            },
            label = "kx_mobile_step_transition",
          ) { step ->
            if (step == 0) {
              KxStartCard(state, vm, onScanQr)
            } else {
              KxRespondCard(state, vm, onScanQr)
            }
          }
        }
      }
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
  }
}

@Composable
private fun KxStartCard(
  state: AlienUiState,
  vm: MainViewModel,
  onScanQr: (QrTarget) -> Unit,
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
      Text(s.card1Title, color = c.tx, fontFamily = VazirmatnFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
      Spacer(Modifier.height(2.dp))
      Text(s.card1Hint, color = c.mu, fontFamily = VazirmatnFontFamily, fontSize = 13.sp)
      Spacer(Modifier.height(10.dp))
      AlienButton(
        text = s.makeOffer,
        onClick = vm::kxStart,
        primary = true,
        compact = true,
        enabled = !state.busy,
        modifier = Modifier.fillMaxWidth(),
        tag = "kx_make_offer_button",
      )
      Spacer(Modifier.height(8.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AlienButton(
          text = s.copyOffer,
          onClick = { vm.copyText(state.kxOfferOut) },
          compact = true,
          modifier = Modifier.weight(1.3f),
          tag = "kx_copy_offer_button",
        )
        AlienButton(
          text = s.qr,
          onClick = { vm.showQrFor(QrTarget.OFFER_OUT) },
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "kx_qr_offer_button",
        )
      }
      Spacer(Modifier.height(8.dp))
      AlienField(
        value = state.kxOfferOut,
        onValueChange = {},
        placeholder = s.offerPlaceholder,
        readOnly = true,
        fontFamily = if (AlienCodec.isG(state.kxOfferOut)) AlienGlyphFontFamily else JetBrainsMonoFontFamily,
        fontSizeSp = 13,
        minHeight = 82.dp,
        tag = "kx_offer_out_field",
      )
      Spacer(Modifier.height(10.dp))
      AlienField(
        value = state.kxReplyIn,
        onValueChange = vm::onKxReplyInChange,
        placeholder = s.replyPlaceholderPaste,
        fontFamily = if (AlienCodec.isG(state.kxReplyIn)) AlienGlyphFontFamily else JetBrainsMonoFontFamily,
        fontSizeSp = 13,
        minHeight = 82.dp,
        tag = "kx_reply_in_field",
      )
      Spacer(Modifier.height(8.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AlienButton(
          text = s.paste,
          onClick = { vm.pasteInto("kr") },
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "kx_paste_reply_button",
        )
        AlienButton(
          text = s.scanQr,
          onClick = { onScanQr(QrTarget.REPLY_IN) },
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "kx_scan_reply_button",
        )
      }
      Spacer(Modifier.height(8.dp))
      AlienButton(
        text = s.finish,
        onClick = vm::kxFinish,
        primary = true,
        compact = true,
        enabled = !state.busy,
        modifier = Modifier.fillMaxWidth(),
        tag = "kx_finish_button",
      )
    }
  }
}

@Composable
private fun KxRespondCard(
  state: AlienUiState,
  vm: MainViewModel,
  onScanQr: (QrTarget) -> Unit,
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
      Text(s.card2Title, color = c.tx, fontFamily = VazirmatnFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
      Spacer(Modifier.height(2.dp))
      Text(s.card2Hint, color = c.mu, fontFamily = VazirmatnFontFamily, fontSize = 13.sp)
      Spacer(Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AlienButton(
          text = s.pasteOffer,
          onClick = { vm.pasteInto("kt") },
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "kx_paste_offer_button",
        )
        AlienButton(
          text = s.scanQr,
          onClick = { onScanQr(QrTarget.OFFER_IN) },
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "kx_scan_offer_button",
        )
      }
      Spacer(Modifier.height(8.dp))
      AlienField(
        value = state.kxOfferIn,
        onValueChange = vm::onKxOfferInChange,
        placeholder = s.offerPlaceholderPaste,
        fontFamily = if (AlienCodec.isG(state.kxOfferIn)) AlienGlyphFontFamily else JetBrainsMonoFontFamily,
        fontSizeSp = 13,
        minHeight = 82.dp,
        tag = "kx_offer_in_field",
      )
      Spacer(Modifier.height(8.dp))
      AlienButton(
        text = s.makeReply,
        onClick = vm::kxRespond,
        primary = true,
        compact = true,
        enabled = !state.busy,
        modifier = Modifier.fillMaxWidth(),
        tag = "kx_make_reply_button",
      )
      Spacer(Modifier.height(10.dp))
      AlienField(
        value = state.kxReplyOut,
        onValueChange = {},
        placeholder = s.replyPlaceholder,
        readOnly = true,
        fontFamily = if (AlienCodec.isG(state.kxReplyOut)) AlienGlyphFontFamily else JetBrainsMonoFontFamily,
        fontSizeSp = 13,
        minHeight = 82.dp,
        tag = "kx_reply_out_field",
      )
      Spacer(Modifier.height(8.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        AlienButton(
          text = s.copyReply,
          onClick = { vm.copyText(state.kxReplyOut) },
          compact = true,
          modifier = Modifier.weight(1.3f),
          tag = "kx_copy_reply_button",
        )
        AlienButton(
          text = s.qr,
          onClick = { vm.showQrFor(QrTarget.REPLY_OUT) },
          compact = true,
          modifier = Modifier.weight(1f),
          tag = "kx_qr_reply_button",
        )
      }
    }
  }
}
