package com.daniyal.alienencryption.utils

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

object FileSaver {
  fun saveFileToDownloads(
    context: Context,
    sourceFile: File,
    displayName: String,
    mimeType: String,
  ): Boolean {
    return try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values =
          ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
          }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
        resolver.openOutputStream(uri)?.use { out ->
          FileInputStream(sourceFile).use { input -> input.copyTo(out) }
        } ?: return false
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        true
      } else {
        @Suppress("DEPRECATION")
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!dir.exists()) dir.mkdirs()
        val target = File(dir, displayName)
        FileInputStream(sourceFile).use { input ->
          FileOutputStream(target).use { out -> input.copyTo(out) }
        }
        true
      }
    } catch (_: Exception) {
      false
    }
  }

  fun writeFileToUri(context: Context, sourceFile: File, destUri: Uri): Boolean {
    return try {
      context.contentResolver.openOutputStream(destUri)?.use { out ->
        FileInputStream(sourceFile).use { input -> input.copyTo(out) }
      } != null
    } catch (_: Exception) {
      false
    }
  }

  fun writeTextToUri(context: Context, text: String, destUri: Uri): Boolean {
    return try {
      context.contentResolver.openOutputStream(destUri)?.use { out ->
        out.write(text.toByteArray(Charsets.UTF_8))
      } != null
    } catch (_: Exception) {
      false
    }
  }

  fun shareText(context: Context, text: String): Boolean {
    return try {
      val intent =
        Intent(Intent.ACTION_SEND).apply {
          type = "text/plain"
          putExtra(Intent.EXTRA_TEXT, text)
        }
      context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      true
    } catch (_: Exception) {
      false
    }
  }

  fun shareFile(context: Context, file: File, mimeType: String): Boolean {
    return try {
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
      val intent =
        Intent(Intent.ACTION_SEND).apply {
          type = mimeType
          putExtra(Intent.EXTRA_STREAM, uri)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      true
    } catch (_: Exception) {
      false
    }
  }

  fun writeQrPngToCache(context: Context, bitmap: Bitmap): File {
    val qrDir = File(context.cacheDir, "qr_shared").apply { mkdirs() }
    qrDir.listFiles()
      ?.sortedByDescending { it.lastModified() }
      ?.drop(3)
      ?.forEach { it.delete() }
    val outFile = File(qrDir, "alien_qr_${System.currentTimeMillis()}.png")
    FileOutputStream(outFile).use { out ->
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    return outFile
  }

  fun createQrContentUri(context: Context, bitmap: Bitmap): Uri {
    val pngFile = writeQrPngToCache(context, bitmap)
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pngFile)
  }

  fun setClipboardUri(context: Context, label: String, uri: Uri): Boolean {
    return try {
      val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
      cm.setPrimaryClip(ClipData.newUri(context.contentResolver, label, uri))
      true
    } catch (_: Exception) {
      false
    }
  }
}
