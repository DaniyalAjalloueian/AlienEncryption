package com.daniyal.alienencryption.ui.components

import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.daniyal.alienencryption.crypto.FileCryptoEngine
import com.daniyal.alienencryption.i18n.AlienStrings
import com.daniyal.alienencryption.i18n.AppLang
import com.daniyal.alienencryption.i18n.StringsRepo
import com.daniyal.alienencryption.ui.ActiveDialog
import com.daniyal.alienencryption.ui.theme.JetBrainsMonoFontFamily
import com.daniyal.alienencryption.ui.theme.LocalAlienColors
import com.daniyal.alienencryption.ui.theme.VazirmatnFontFamily

@Composable
fun AddVaultEntryDialog(
  dialog: ActiveDialog.AddVaultEntry,
  strings: AlienStrings,
  onSave: (label: String, secret: String, note: String) -> Unit,
  onDismiss: () -> Unit,
) {
  val c = LocalAlienColors.current
  var label by remember(dialog.defaultLabel, dialog.isRsa) { mutableStateOf(dialog.defaultLabel) }
  var secret by remember(dialog.defaultSecret, dialog.isRsa) { mutableStateOf(dialog.defaultSecret) }
  var note by remember(dialog.defaultLabel, dialog.isRsa) { mutableStateOf("") }
  var revealSecret by remember { mutableStateOf(false) }

  Dialog(onDismissRequest = onDismiss) {
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = c.sf,
      border = BorderStroke(1.dp, c.ln),
      modifier = Modifier.widthIn(max = 400.dp),
    ) {
      Column(modifier = Modifier.padding(18.dp)) {
        Text(
          text = if (dialog.isRsa) strings.rsaSaveVaultDialogTitle else strings.vaultEntryAddTitle,
          color = c.tx,
          fontFamily = VazirmatnFontFamily,
          fontWeight = FontWeight.Bold,
          fontSize = 16.sp,
        )
        Spacer(Modifier.height(10.dp))
        AlienField(
          value = label,
          onValueChange = { label = it },
          placeholder = strings.vaultEntryTitlePh,
          singleLine = true,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
          tag = "vault_entry_label_input",
        )
        Spacer(Modifier.height(8.dp))
        if (dialog.isRsa) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = c.fd,
            border = BorderStroke(1.dp, c.ln),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              if (dialog.rsaPubPem.isNotBlank()) {
                Text(
                  text = "✓ ${strings.vaultRsaPubIncluded}",
                  color = c.ok,
                  fontFamily = VazirmatnFontFamily,
                  fontSize = 12.sp,
                )
              }
              if (dialog.rsaPrivPem.isNotBlank()) {
                Text(
                  text = "✓ ${strings.vaultRsaPrivIncluded}",
                  color = c.ok,
                  fontFamily = VazirmatnFontFamily,
                  fontSize = 12.sp,
                )
              }
            }
          }
        } else {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            AlienField(
              value = secret,
              onValueChange = { secret = it },
              placeholder = strings.vaultEntrySecretPh,
              singleLine = true,
              masked = !revealSecret,
              fontFamily = JetBrainsMonoFontFamily,
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
              modifier = Modifier.weight(1f),
              tag = "vault_entry_secret_input",
            )
            IconButton(
              onClick = { revealSecret = !revealSecret },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("vault_entry_secret_toggle_button"),
            ) {
              Icon(
                imageVector = if (revealSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                contentDescription = if (revealSecret) strings.hide else strings.show,
                tint = c.mu,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
        Spacer(Modifier.height(8.dp))
        AlienField(
          value = note,
          onValueChange = { note = it },
          placeholder = strings.vaultEntryNotePh,
          singleLine = true,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
          tag = "vault_entry_note_input",
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          AlienButton(
            text = strings.continueBtn,
            onClick = { onSave(label, secret, note) },
            primary = true,
            compact = true,
            modifier = Modifier.weight(1f),
            tag = "vault_entry_save_button",
          )
          AlienButton(
            text = strings.cancelBtn,
            onClick = onDismiss,
            compact = true,
            modifier = Modifier.weight(1f),
            tag = "vault_entry_cancel_button",
          )
        }
      }
    }
  }
}

@Composable
fun ConfirmRemoveOriginalsDialog(
  dialog: ActiveDialog.ConfirmRemoveOriginals,
  strings: AlienStrings,
  lang: AppLang,
  onKeep: () -> Unit,
  onRemoveOriginals: () -> Unit,
) {
  val c = LocalAlienColors.current
  val bodyText =
    StringsRepo.fmt(
      strings.removeOriginalsBody,
      "n" to StringsRepo.locNum(dialog.uris.size, lang),
    )

  Dialog(onDismissRequest = onKeep) {
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = c.sf,
      border = BorderStroke(1.dp, c.ln),
      modifier = Modifier.widthIn(max = 400.dp),
    ) {
      Column(modifier = Modifier.padding(18.dp)) {
        Text(
          text = strings.removeOriginalsTitle,
          color = c.tx,
          fontFamily = VazirmatnFontFamily,
          fontWeight = FontWeight.Bold,
          fontSize = 16.sp,
        )
        Spacer(Modifier.height(8.dp))
        Text(
          text = bodyText,
          color = c.mu,
          fontFamily = VazirmatnFontFamily,
          fontSize = 13.sp,
          lineHeight = 19.sp,
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          AlienButton(
            text = strings.removeOriginalsKeep,
            onClick = onKeep,
            compact = true,
            modifier = Modifier.weight(1f),
            tag = "remove_originals_keep_button",
          )
          AlienButton(
            text = strings.removeOriginalsDelete,
            onClick = onRemoveOriginals,
            primary = true,
            compact = true,
            modifier = Modifier.weight(1.15f),
            tag = "remove_originals_confirm_button",
          )
        }
      }
    }
  }
}

@Composable
fun MediaVaultViewerDialog(
  dialog: ActiveDialog.MediaVaultViewer,
  strings: AlienStrings,
  onExport: () -> Unit,
  onDelete: () -> Unit,
  onClose: () -> Unit,
) {
  val c = LocalAlienColors.current
  val entry = dialog.entry
  val imageBmp = remember(dialog.imageBitmap) { dialog.imageBitmap?.asImageBitmap() }

  Dialog(
    onDismissRequest = onClose,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = c.sf,
      border = BorderStroke(1.dp, c.ln),
      modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 560.dp),
    ) {
      Column(modifier = Modifier.padding(16.dp)) {
        Text(
          text = entry.displayName,
          color = c.tx,
          fontFamily = VazirmatnFontFamily,
          fontWeight = FontWeight.Bold,
          fontSize = 15.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
          text =
            "${if (entry.isVideo) strings.mediaVaultVideoBadge else strings.mediaVaultPhotoBadge} · " +
              FileCryptoEngine.formatSize(entry.sizeBytes),
          color = c.mu,
          fontFamily = JetBrainsMonoFontFamily,
          fontSize = 12.sp,
        )
        Spacer(Modifier.height(10.dp))

        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier
              .fillMaxWidth()
              .heightIn(min = 220.dp, max = 440.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(Color.Black),
        ) {
          when {
            imageBmp != null -> {
              Image(
                bitmap = imageBmp,
                contentDescription = entry.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp),
              )
            }
            dialog.videoFile != null -> {
              val videoUri = remember(dialog.videoFile) { Uri.fromFile(dialog.videoFile) }
              var videoViewRef by remember { mutableStateOf<VideoView?>(null) }

              DisposableEffect(videoUri) {
                onDispose {
                  try {
                    videoViewRef?.stopPlayback()
                  } catch (_: Exception) {
                  }
                }
              }

              AndroidView(
                modifier = Modifier.fillMaxWidth().height(340.dp),
                factory = { ctx ->
                  VideoView(ctx).apply {
                    videoViewRef = this
                    val controller = MediaController(ctx)
                    controller.setAnchorView(this)
                    setMediaController(controller)
                    setOnErrorListener { _, _, _ -> true }
                    try {
                      setVideoURI(videoUri)
                      setOnPreparedListener { mp ->
                        mp.isLooping = false
                        start()
                      }
                    } catch (_: Exception) {
                    }
                  }
                },
              )
            }
          }
        }

        Spacer(Modifier.height(12.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          AlienButton(
            text = strings.mediaVaultExportBtn,
            onClick = onExport,
            compact = true,
            modifier = Modifier.weight(1.3f),
            tag = "media_viewer_export_button",
          )
          AlienButton(
            text = strings.mediaVaultRemoveBtn,
            onClick = onDelete,
            compact = true,
            modifier = Modifier.weight(0.95f),
            tag = "media_viewer_delete_button",
          )
          AlienButton(
            text = strings.closeBtn,
            onClick = onClose,
            primary = true,
            compact = true,
            modifier = Modifier.weight(0.95f),
            tag = "media_viewer_close_button",
          )
        }
      }
    }
  }
}

@Composable
fun AppLockOverlay(
  strings: AlienStrings,
  onUnlockClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val c = LocalAlienColors.current
  Surface(
    color = c.bg,
    modifier = modifier.fillMaxSize(),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.fillMaxSize().padding(24.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(20.dp),
        color = c.sf,
        border = BorderStroke(1.dp, c.ln),
        modifier = Modifier.fillMaxWidth().widthIn(max = 380.dp),
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.padding(24.dp),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier =
              Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(c.ac.copy(alpha = 0.14f)),
          ) {
            Icon(
              imageVector = Icons.Rounded.Fingerprint,
              contentDescription = strings.bioAppLockUnlockBtn,
              tint = c.ac,
              modifier = Modifier.size(38.dp),
            )
          }
          Spacer(Modifier.height(16.dp))
          Text(
            text = strings.bioAppLockScreenTitle,
            color = c.tx,
            fontFamily = VazirmatnFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            textAlign = TextAlign.Center,
          )
          Spacer(Modifier.height(6.dp))
          Text(
            text = strings.bioAppLockScreenDesc,
            color = c.mu,
            fontFamily = VazirmatnFontFamily,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            textAlign = TextAlign.Center,
          )
          Spacer(Modifier.height(20.dp))
          AlienButton(
            text = strings.bioAppLockUnlockBtn,
            onClick = onUnlockClick,
            primary = true,
            modifier = Modifier.fillMaxWidth(),
            tag = "app_lock_unlock_button",
          )
        }
      }
    }
  }
}
