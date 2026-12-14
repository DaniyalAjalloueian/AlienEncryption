package com.daniyal.alienencryption.ui.components

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.daniyal.alienencryption.crypto.FileCryptoEngine
import com.daniyal.alienencryption.i18n.AlienStrings
import com.daniyal.alienencryption.i18n.AppLang
import com.daniyal.alienencryption.i18n.StringsRepo
import com.daniyal.alienencryption.ui.InAppPickerTarget
import com.daniyal.alienencryption.ui.theme.JetBrainsMonoFontFamily
import com.daniyal.alienencryption.ui.theme.LocalAlienColors
import com.daniyal.alienencryption.ui.theme.VazirmatnFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private data class BrowserLocation(
  val id: String,
  val label: String,
  val dir: File?,
  val isMediaStore: Boolean = false,
)

private data class BrowserEntry(
  val name: String,
  val isDirectory: Boolean,
  val sizeBytes: Long,
  val uri: Uri,
  val file: File?,
  val isImage: Boolean = false,
  val isVideo: Boolean = false,
)

@Composable
fun InAppFileBrowserDialog(
  target: InAppPickerTarget,
  strings: AlienStrings,
  lang: AppLang,
  onConfirm: (List<Uri>) -> Unit,
  onDismiss: () -> Unit,
) {
  val c = LocalAlienColors.current
  val context = LocalContext.current
  val multiSelect = target == InAppPickerTarget.FILES || target == InAppPickerTarget.VAULT_MEDIA

  val locations = remember(context, strings, target) {
    buildList {
      val extDl = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
      val pubDl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
      val pubDocs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
      val pubPics = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
      val appRoot = context.getExternalFilesDir(null) ?: context.filesDir

      if (target == InAppPickerTarget.VAULT_MEDIA || target == InAppPickerTarget.QR_IMAGE) {
        add(BrowserLocation("media", strings.filePickerLocRecentMedia, null, isMediaStore = true))
        if (pubPics != null) add(BrowserLocation("pics", strings.filePickerLocPictures, pubPics))
        if (pubDl != null) add(BrowserLocation("pub_dl", strings.filePickerLocDownloads, pubDl))
        if (extDl != null) add(BrowserLocation("app_files", strings.filePickerLocAppFiles, extDl))
      } else {
        if (pubDl != null) add(BrowserLocation("pub_dl", strings.filePickerLocDownloads, pubDl))
        if (pubDocs != null) add(BrowserLocation("pub_docs", strings.filePickerLocDocuments, pubDocs))
        if (extDl != null) {
          add(BrowserLocation("app_dl", strings.filePickerLocAppFiles, extDl))
        } else {
          add(BrowserLocation("app_files", strings.filePickerLocAppFiles, appRoot))
        }
        if (pubPics != null) add(BrowserLocation("pics", strings.filePickerLocPictures, pubPics))
        if (target != InAppPickerTarget.FOLDER) {
          add(BrowserLocation("media", strings.filePickerLocRecentMedia, null, isMediaStore = true))
        }
      }
    }
  }

  var activeLocId by remember { mutableStateOf(locations.firstOrNull()?.id ?: "app_files") }
  var currentDir by remember { mutableStateOf(locations.firstOrNull()?.dir) }
  var entries by remember { mutableStateOf<List<BrowserEntry>>(emptyList()) }
  val selectedUris = remember { mutableStateListOf<Uri>() }

  LaunchedEffect(activeLocId, currentDir, target) {
    val activeLoc = locations.firstOrNull { it.id == activeLocId }
    entries =
      withContext(Dispatchers.IO) {
        if (activeLoc?.isMediaStore == true) {
          queryMediaStoreEntries(context, target)
        } else {
          listDirectoryEntries(currentDir, target)
        }
      }
  }

  val titleText =
    when (target) {
      InAppPickerTarget.FILES -> strings.filePickerTitle
      InAppPickerTarget.FOLDER -> strings.filePickerFolderTitle
      InAppPickerTarget.PEM -> strings.filePickerPemTitle
      InAppPickerTarget.VAULT_MEDIA -> strings.filePickerMediaTitle
      InAppPickerTarget.QR_IMAGE -> strings.filePickerQrTitle
    }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = c.sf,
      border = BorderStroke(1.dp, c.ln),
      modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 500.dp),
    ) {
      Column(modifier = Modifier.padding(16.dp)) {
        Text(
          text = titleText,
          color = c.tx,
          fontFamily = VazirmatnFontFamily,
          fontWeight = FontWeight.Bold,
          fontSize = 16.sp,
          modifier = Modifier.testTag("inapp_picker_title"),
        )
        Spacer(Modifier.height(10.dp))

        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          locations.forEach { loc ->
            val active = loc.id == activeLocId
            Surface(
              onClick = {
                activeLocId = loc.id
                currentDir = loc.dir
                selectedUris.clear()
              },
              shape = RoundedCornerShape(999.dp),
              color = if (active) c.ac else c.fd,
              border = BorderStroke(1.dp, if (active) c.ac else c.ln),
            ) {
              Text(
                text = loc.label,
                color = if (active) c.ai else c.tx,
                fontFamily = VazirmatnFontFamily,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
              )
            }
          }
        }

        val dir = currentDir
        if (dir != null) {
          Spacer(Modifier.height(8.dp))
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            val parent = dir.parentFile
            if (parent != null && parent.canRead()) {
              Surface(
                onClick = { currentDir = parent },
                shape = RoundedCornerShape(8.dp),
                color = c.fd,
                border = BorderStroke(1.dp, c.ln),
                modifier = Modifier.minimumInteractiveComponentSize().testTag("inapp_picker_up_button"),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = strings.filePickerUpBtn,
                    tint = c.tx,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text = strings.filePickerUpBtn,
                    color = c.tx,
                    fontFamily = VazirmatnFontFamily,
                    fontSize = 12.sp,
                  )
                }
              }
            }
            Text(
              text = dir.name.ifEmpty { dir.absolutePath },
              color = c.mu,
              fontFamily = JetBrainsMonoFontFamily,
              fontSize = 11.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
          }
        }

        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = c.ln, thickness = 1.dp)

        if (entries.isEmpty()) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxWidth().height(170.dp),
          ) {
            Text(
              text = strings.filePickerEmptyFolder,
              color = c.mu,
              fontFamily = VazirmatnFontFamily,
              fontSize = 13.sp,
            )
          }
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 300.dp),
          ) {
            itemsIndexed(entries, key = { idx, item -> "${idx}_${item.uri}" }) { idx, item ->
              val isSelected = selectedUris.contains(item.uri)
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) c.ac.copy(alpha = 0.12f) else c.sf)
                    .clickable {
                      if (item.isDirectory && item.file != null) {
                        currentDir = item.file
                      } else if (multiSelect) {
                        if (isSelected) selectedUris.remove(item.uri) else selectedUris.add(item.uri)
                      } else if (target != InAppPickerTarget.FOLDER) {
                        onConfirm(listOf(item.uri))
                      }
                    }
                    .minimumInteractiveComponentSize()
                    .padding(horizontal = 8.dp, vertical = 8.dp)
                    .testTag("inapp_picker_item_$idx"),
              ) {
                Icon(
                  imageVector =
                    when {
                      item.isDirectory -> Icons.Rounded.Folder
                      item.isVideo -> Icons.Rounded.VideoFile
                      item.isImage -> Icons.Rounded.Image
                      else -> Icons.Rounded.Description
                    },
                  contentDescription = null,
                  tint = if (item.isDirectory) c.ac else c.mu,
                  modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = item.name,
                    color = c.tx,
                    fontFamily = VazirmatnFontFamily,
                    fontWeight = if (item.isDirectory) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  if (!item.isDirectory && item.sizeBytes > 0L) {
                    Text(
                      text = FileCryptoEngine.formatSize(item.sizeBytes),
                      color = c.mu,
                      fontFamily = JetBrainsMonoFontFamily,
                      fontSize = 11.sp,
                    )
                  }
                }
                if (multiSelect && !item.isDirectory) {
                  Icon(
                    imageVector = if (isSelected) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                    contentDescription = null,
                    tint = if (isSelected) c.ac else c.mu,
                    modifier = Modifier.size(20.dp),
                  )
                }
              }
              HorizontalDivider(color = c.ln.copy(alpha = 0.5f), thickness = 0.5.dp)
            }
          }
        }

        Spacer(Modifier.height(12.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (target == InAppPickerTarget.FOLDER && dir != null) {
            AlienButton(
              text = strings.filePickerSelectFolder,
              onClick = { onConfirm(listOf(Uri.fromFile(dir))) },
              primary = true,
              compact = true,
              modifier = Modifier.weight(1f),
              tag = "inapp_picker_select_folder_button",
            )
          } else if (multiSelect) {
            AlienButton(
              text = StringsRepo.fmt(strings.filePickerAddSelected, "n" to StringsRepo.locNum(selectedUris.size, lang)),
              onClick = { onConfirm(selectedUris.toList()) },
              primary = true,
              compact = true,
              enabled = selectedUris.isNotEmpty(),
              modifier = Modifier.weight(1f),
              tag = "inapp_picker_confirm_button",
            )
          }
          AlienButton(
            text = strings.cancelBtn,
            onClick = onDismiss,
            compact = true,
            modifier = Modifier.weight(if (multiSelect || target == InAppPickerTarget.FOLDER) 0.7f else 1f),
            tag = "inapp_picker_cancel_button",
          )
        }
      }
    }
  }
}

private fun listDirectoryEntries(dir: File?, target: InAppPickerTarget): List<BrowserEntry> {
  if (dir == null || !dir.exists() || !dir.isDirectory) return emptyList()
  val children =
    try {
      dir.listFiles() ?: emptyArray()
    } catch (_: Exception) {
      emptyArray()
    }
  return children
    .filter { !it.name.startsWith(".") }
    .filter { f ->
      when (target) {
        InAppPickerTarget.FOLDER -> f.isDirectory
        InAppPickerTarget.QR_IMAGE -> f.isDirectory || isImageFileName(f.name)
        InAppPickerTarget.VAULT_MEDIA -> f.isDirectory || isImageFileName(f.name) || isVideoFileName(f.name)
        else -> true
      }
    }
    .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
    .map { f ->
      BrowserEntry(
        name = f.name,
        isDirectory = f.isDirectory,
        sizeBytes = if (f.isDirectory) 0L else f.length(),
        uri = Uri.fromFile(f),
        file = f,
        isImage = !f.isDirectory && isImageFileName(f.name),
        isVideo = !f.isDirectory && isVideoFileName(f.name),
      )
    }
}

private fun queryMediaStoreEntries(context: Context, target: InAppPickerTarget): List<BrowserEntry> {
  val out = ArrayList<BrowserEntry>()
  val urisToQuery =
    when (target) {
      InAppPickerTarget.QR_IMAGE -> listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI to false)
      InAppPickerTarget.VAULT_MEDIA ->
        listOf(
          MediaStore.Images.Media.EXTERNAL_CONTENT_URI to false,
          MediaStore.Video.Media.EXTERNAL_CONTENT_URI to true,
        )
      else ->
        buildList {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            add(MediaStore.Downloads.EXTERNAL_CONTENT_URI to false)
          }
          add(MediaStore.Images.Media.EXTERNAL_CONTENT_URI to false)
          add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI to true)
        }
    }

  val projection = arrayOf(
    MediaStore.MediaColumns._ID,
    MediaStore.MediaColumns.DISPLAY_NAME,
    MediaStore.MediaColumns.SIZE,
  )
  for ((collection, isVid) in urisToQuery) {
    try {
      context.contentResolver.query(
        collection,
        projection,
        null,
        null,
        "${MediaStore.MediaColumns.DATE_ADDED} DESC",
      )?.use { cursor ->
        val idCol = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
        val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
        val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
        var count = 0
        while (cursor.moveToNext() && count < 80) {
          if (idCol < 0) continue
          val id = cursor.getLong(idCol)
          val name = if (nameCol >= 0) cursor.getString(nameCol) ?: "file_$id" else "file_$id"
          val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
          val itemUri = ContentUris.withAppendedId(collection, id)
          out.add(
            BrowserEntry(
              name = name,
              isDirectory = false,
              sizeBytes = size,
              uri = itemUri,
              file = null,
              isImage = !isVid && isImageFileName(name),
              isVideo = isVid || isVideoFileName(name),
            ),
          )
          count++
        }
      }
    } catch (_: Exception) {
    }
  }
  return out
}

private fun isImageFileName(name: String): Boolean {
  val ext = name.substringAfterLast('.', "").lowercase()
  return ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
}

private fun isVideoFileName(name: String): Boolean {
  val ext = name.substringAfterLast('.', "").lowercase()
  return ext in setOf("mp4", "mov", "mkv", "avi", "webm", "m4v", "3gp")
}
