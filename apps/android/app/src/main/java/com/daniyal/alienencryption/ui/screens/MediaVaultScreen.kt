package com.daniyal.alienencryption.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PlayCircleFilled
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daniyal.alienencryption.crypto.FileCryptoEngine
import com.daniyal.alienencryption.i18n.AlienStrings
import com.daniyal.alienencryption.ui.AlienUiState
import com.daniyal.alienencryption.ui.MainViewModel
import com.daniyal.alienencryption.ui.MediaVaultItemUi
import com.daniyal.alienencryption.ui.StatusTone
import com.daniyal.alienencryption.ui.components.AlienButton
import com.daniyal.alienencryption.ui.components.AlienSwitchRow
import com.daniyal.alienencryption.ui.components.AlienTextLinkButton
import com.daniyal.alienencryption.ui.theme.JetBrainsMonoFontFamily
import com.daniyal.alienencryption.ui.theme.LocalAlienColors
import com.daniyal.alienencryption.ui.theme.VazirmatnFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaVaultScreen(
  state: AlienUiState,
  vm: MainViewModel,
  onPickVisualMedia: () -> Unit,
  onPickMediaFiles: () -> Unit,
) {
  val c = LocalAlienColors.current
  val s = state.strings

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
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(14.dp),
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier
              .size(42.dp)
              .clip(CircleShape)
              .background(c.ac.copy(alpha = 0.14f)),
        ) {
          Icon(
            imageVector = if (state.mediaVaultUnlocked) Icons.Rounded.Shield else Icons.Rounded.Lock,
            contentDescription = null,
            tint = c.ac,
            modifier = Modifier.size(22.dp),
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = s.mediaVaultTitle,
            color = c.tx,
            fontFamily = VazirmatnFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
          )
          Spacer(Modifier.height(2.dp))
          Text(
            text = s.mediaVaultSubtitle,
            color = c.mu,
            fontFamily = VazirmatnFontFamily,
            fontSize = 12.sp,
            lineHeight = 17.sp,
          )
        }
      }
    }

    val vaultUiPhase =
      when {
        !state.mediaVaultExists -> 0
        !state.mediaVaultUnlocked -> 1
        else -> 2
      }

    AnimatedContent(
      targetState = vaultUiPhase,
      transitionSpec = {
        fadeIn(tween(180)) togetherWith fadeOut(tween(120))
      },
      label = "media_vault_phase_transition",
    ) { phase ->
      when (phase) {
        0 -> {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = c.sf,
          border = BorderStroke(1.dp, c.ln),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(18.dp),
          ) {
            Box(
              contentAlignment = Alignment.Center,
              modifier =
                Modifier
                  .size(56.dp)
                  .clip(CircleShape)
                  .background(c.ac.copy(alpha = 0.14f)),
            ) {
              Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = c.ac,
                modifier = Modifier.size(28.dp),
              )
            }
            Spacer(Modifier.height(12.dp))
            Text(
              text = s.mediaVaultCreateTitle,
              color = c.tx,
              fontFamily = VazirmatnFontFamily,
              fontWeight = FontWeight.Bold,
              fontSize = 16.sp,
              textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
              text = s.mediaVaultCreateDesc,
              color = c.mu,
              fontFamily = VazirmatnFontFamily,
              fontSize = 13.sp,
              lineHeight = 19.sp,
              textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            AlienButton(
              text = s.mediaVaultCreateBtn,
              onClick = vm::openMediaVaultCreate,
              primary = true,
              enabled = !state.busy,
              modifier = Modifier.fillMaxWidth(),
              tag = "media_vault_create_button",
            )
          }
        }
      }

        1 -> {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = c.sf,
          border = BorderStroke(1.dp, c.ln),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(18.dp),
          ) {
            Box(
              contentAlignment = Alignment.Center,
              modifier =
                Modifier
                  .size(56.dp)
                  .clip(CircleShape)
                  .background(c.ac.copy(alpha = 0.14f)),
            ) {
              Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = c.ac,
                modifier = Modifier.size(28.dp),
              )
            }
            Spacer(Modifier.height(12.dp))
            Text(
              text = s.mediaVaultLockedTitle,
              color = c.tx,
              fontFamily = VazirmatnFontFamily,
              fontWeight = FontWeight.Bold,
              fontSize = 16.sp,
              textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
              text = s.mediaVaultLockedDesc,
              color = c.mu,
              fontFamily = VazirmatnFontFamily,
              fontSize = 13.sp,
              lineHeight = 19.sp,
              textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            if (state.mediaVaultBioEnabled) {
              AlienButton(
                text = s.bioUnlockBtn,
                onClick = vm::unlockMediaVaultWithBiometric,
                primary = true,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
                tag = "media_vault_bio_unlock_button",
              )
              Spacer(Modifier.height(8.dp))
            }
            AlienButton(
              text = s.vaultUnlockBtn,
              onClick = vm::openMediaVaultUnlock,
              primary = !state.mediaVaultBioEnabled,
              enabled = !state.busy,
              modifier = Modifier.fillMaxWidth(),
              tag = "media_vault_unlock_button",
            )
            Spacer(Modifier.height(6.dp))
            AlienTextLinkButton(
              text = s.mediaVaultDeleteVaultBtn,
              onClick = vm::askDeleteEntireMediaVault,
              enabled = !state.busy,
              tag = "media_vault_delete_vault_button",
            )
          }
        }
      }

        else -> {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = c.sf,
          border = BorderStroke(1.dp, c.ln),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(14.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              AlienButton(
                text = s.mediaVaultAddMedia,
                onClick = onPickVisualMedia,
                primary = true,
                compact = true,
                enabled = !state.busy,
                modifier = Modifier.weight(1.35f),
                tag = "media_vault_add_button",
              )
              AlienButton(
                text = s.mediaVaultAddFromFiles,
                onClick = onPickMediaFiles,
                compact = true,
                enabled = !state.busy,
                modifier = Modifier.weight(1f),
                tag = "media_vault_add_files_button",
              )
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = c.ln, thickness = 1.dp)
            Spacer(Modifier.height(6.dp))
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              AlienTextLinkButton(
                text = s.mediaVaultLockBtn,
                onClick = vm::lockMediaVault,
                enabled = !state.busy,
                tag = "media_vault_lock_button",
              )
              AlienTextLinkButton(
                text = s.mediaVaultChangePwBtn,
                onClick = vm::openMediaVaultChangePassword,
                enabled = !state.busy,
                tag = "media_vault_change_pw_button",
              )
              AlienTextLinkButton(
                text = s.mediaVaultDeleteVaultBtn,
                onClick = vm::askDeleteEntireMediaVault,
                enabled = !state.busy,
                tag = "media_vault_delete_vault_button",
              )
            }
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = c.ln, thickness = 1.dp)
            Spacer(Modifier.height(4.dp))
            AlienSwitchRow(
              checked = state.mediaVaultBioEnabled,
              onCheckedChange = vm::onToggleMediaVaultBiometric,
              title = s.bioMediaVaultTitle,
              description = s.bioMediaVaultDesc,
              tag = "media_vault_tab_bio_switch",
            )
          }
        }

        if (state.mediaVaultItems.isEmpty()) {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = c.sf,
            border = BorderStroke(1.dp, c.ln),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = s.mediaVaultEmpty,
              color = c.mu,
              fontFamily = VazirmatnFontFamily,
              fontSize = 13.sp,
              lineHeight = 19.sp,
              textAlign = TextAlign.Center,
              modifier = Modifier.padding(20.dp),
            )
          }
        } else {
          BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val cols = if (maxWidth >= 680.dp) 3 else 2
            val rows = state.mediaVaultItems.chunked(cols)
            Column(
              modifier = Modifier.fillMaxWidth(),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              rows.forEachIndexed { rowIdx, rowItems ->
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  rowItems.forEachIndexed { colIdx, item ->
                    val globalIdx = rowIdx * cols + colIdx
                    MediaVaultGridCard(
                      item = item,
                      strings = s,
                      index = globalIdx,
                      onOpen = { vm.openMediaVaultItem(item.entry) },
                      onExport = { vm.exportMediaVaultItem(item.entry) },
                      onDelete = { vm.askDeleteMediaVaultItem(item.entry) },
                      modifier = Modifier.weight(1f),
                    )
                  }
                  repeat(cols - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                  }
                }
              }
            }
          }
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
private fun MediaVaultGridCard(
  item: MediaVaultItemUi,
  strings: AlienStrings,
  index: Int,
  onOpen: () -> Unit,
  onExport: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val c = LocalAlienColors.current
  val entry = item.entry
  val thumbBitmap = item.imageBitmap

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = c.sf,
    border = BorderStroke(1.dp, c.ln),
    modifier = modifier,
  ) {
    Column {
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
            .background(c.fd)
            .clickable(onClick = onOpen)
            .testTag("media_vault_item_$index"),
      ) {
        if (thumbBitmap != null) {
          Image(
            bitmap = thumbBitmap,
            contentDescription = entry.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Icon(
            imageVector = if (entry.isVideo) Icons.Rounded.Videocam else Icons.Rounded.Photo,
            contentDescription = entry.displayName,
            tint = c.mu,
            modifier = Modifier.size(36.dp),
          )
        }

        if (entry.isVideo) {
          Icon(
            imageVector = Icons.Rounded.PlayCircleFilled,
            contentDescription = strings.mediaVaultVideoBadge,
            tint = Color.White.copy(alpha = 0.92f),
            modifier = Modifier.size(40.dp),
          )
        }

        val badgeLabel =
          if (entry.isVideo && entry.durationMs > 0L) {
            formatDurationMs(entry.durationMs)
          } else if (entry.isVideo) {
            strings.mediaVaultVideoBadge
          } else {
            strings.mediaVaultPhotoBadge
          }

        Surface(
          shape = RoundedCornerShape(6.dp),
          color = Color.Black.copy(alpha = 0.65f),
          modifier =
            Modifier
              .align(Alignment.BottomStart)
              .padding(6.dp),
        ) {
          Text(
            text = badgeLabel,
            color = Color.White,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
      }

      Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
        Text(
          text = entry.displayName,
          color = c.tx,
          fontFamily = VazirmatnFontFamily,
          fontWeight = FontWeight.Medium,
          fontSize = 12.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = FileCryptoEngine.formatSize(entry.sizeBytes),
          color = c.mu,
          fontFamily = JetBrainsMonoFontFamily,
          fontSize = 11.sp,
          maxLines = 1,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onExport,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("media_vault_export_$index"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Download,
              contentDescription = strings.mediaVaultExportBtn,
              tint = c.ac,
              modifier = Modifier.size(19.dp),
            )
          }
          IconButton(
            onClick = onDelete,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("media_vault_delete_$index"),
          ) {
            Icon(
              imageVector = Icons.Outlined.DeleteOutline,
              contentDescription = strings.mediaVaultRemoveBtn,
              tint = c.er,
              modifier = Modifier.size(19.dp),
            )
          }
        }
      }
    }
  }
}

private fun formatDurationMs(ms: Long): String {
  val totalSec = (ms / 1000L).coerceAtLeast(0L)
  val mins = totalSec / 60L
  val secs = totalSec % 60L
  return "%d:%02d".format(mins, secs)
}
