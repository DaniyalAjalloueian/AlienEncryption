package com.daniyal.alienencryption.crypto

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

enum class VaultEntryKind {
  PASSPHRASE,
  RSA_KEYPAIR,
}

data class PasswordVaultEntry(
  val id: String,
  val label: String,
  val secret: String,
  val note: String = "",
  val createdAt: Long = System.currentTimeMillis(),
  val kind: VaultEntryKind = VaultEntryKind.PASSPHRASE,
  val rsaPublicPem: String = "",
  val rsaPrivatePem: String = "",
)

data class MediaVaultEntry(
  val id: String,
  val displayName: String,
  val mimeType: String,
  val isVideo: Boolean,
  val sizeBytes: Long,
  val durationMs: Long = 0L,
  val addedAt: Long = System.currentTimeMillis(),
)

data class MediaVaultIndex(
  val masterKey: ByteArray,
  val entries: List<MediaVaultEntry>,
)

object VaultCrypto {
  private const val PW_VAULT_VERSION = 2
  const val VAULT_FAST_KDF_ROUNDS = 30_000
  private const val PW_VAULT_FAST_PREFIX = "ALPV3:"

  fun isLegacyFormat(vaultB64: String): Boolean = !vaultB64.startsWith(PW_VAULT_FAST_PREFIX)

  fun encryptPasswordVault(entries: List<PasswordVaultEntry>, password: String): String {
    val arr = JSONArray()
    for (entry in entries) {
      arr.put(
        JSONObject().apply {
          put("id", entry.id)
          put("label", entry.label)
          put("secret", entry.secret)
          put("note", entry.note)
          put("createdAt", entry.createdAt)
          put("kind", if (entry.kind == VaultEntryKind.RSA_KEYPAIR) "rsa" else "pass")
          if (entry.kind == VaultEntryKind.RSA_KEYPAIR) {
            put("pubPem", entry.rsaPublicPem)
            put("privPem", entry.rsaPrivatePem)
          }
        },
      )
    }
    val payload =
      JSONObject().apply {
        put("v", PW_VAULT_VERSION)
        put("entries", arr)
      }.toString()
    val salt = AlienCrypto.randomBytes(16)
    val derived = AlienCrypto.kdf(password, salt, VAULT_FAST_KDF_ROUNDS)
    val sealed = AlienCrypto.sealText(payload, derived, salt)
    return PW_VAULT_FAST_PREFIX + AlienCodec.b64(sealed)
  }

  fun decryptPasswordVault(
    vaultB64: String,
    password: String,
    legacyDefaultLabel: String = "Master key",
  ): List<PasswordVaultEntry> {
    val isFast = vaultB64.startsWith(PW_VAULT_FAST_PREFIX)
    val rawBytes =
      if (isFast) {
        AlienCodec.unb64(vaultB64.removePrefix(PW_VAULT_FAST_PREFIX))
      } else {
        AlienCodec.unb64(vaultB64)
      }
    val rounds = if (isFast) VAULT_FAST_KDF_ROUNDS else 600_000
    val plain =
      AlienCrypto.openText(rawBytes) { salt ->
        AlienCrypto.kdf(password, salt ?: throw CryptoException(CryptoErrorKey.FORMAT), rounds)
      }
    val trimmed = plain.trim()
    if (trimmed.startsWith("{")) {
      try {
        val obj = JSONObject(trimmed)
        if (obj.optInt("v", 0) >= 2 && obj.has("entries")) {
          val arr = obj.getJSONArray("entries")
          val out = ArrayList<PasswordVaultEntry>(arr.length())
          for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            val kindStr = item.optString("kind", "pass")
            val kind = if (kindStr == "rsa") VaultEntryKind.RSA_KEYPAIR else VaultEntryKind.PASSPHRASE
            out.add(
              PasswordVaultEntry(
                id = item.optString("id", UUID.randomUUID().toString()),
                label = item.optString("label", legacyDefaultLabel),
                secret = item.optString("secret", ""),
                note = item.optString("note", ""),
                createdAt = item.optLong("createdAt", System.currentTimeMillis()),
                kind = kind,
                rsaPublicPem = item.optString("pubPem", ""),
                rsaPrivatePem = item.optString("privPem", ""),
              ),
            )
          }
          return out
        }
      } catch (_: Exception) {
        // Fall through to legacy single-string vault migration
      }
    }
    return if (plain.isEmpty()) {
      emptyList()
    } else {
      listOf(
        PasswordVaultEntry(
          id = UUID.randomUUID().toString(),
          label = legacyDefaultLabel,
          secret = plain,
        ),
      )
    }
  }
}

object MediaVaultEngine {
  private val MV_MAGIC = "ALMV".toByteArray(StandardCharsets.UTF_8)
  private const val MV_INDEX_FAST_FLAG: Byte = 0x04
  private const val CHUNK_SIZE = 2 * 1024 * 1024

  private fun vaultDir(context: Context): File =
    File(context.filesDir, "media_vault").apply {
      mkdirs()
      val nomedia = File(this, ".nomedia")
      if (!nomedia.exists()) {
        try {
          nomedia.createNewFile()
        } catch (_: Exception) {
        }
      }
    }

  private fun indexFile(context: Context): File = File(vaultDir(context), "vault_index.enc")

  private fun mediaFile(context: Context, id: String): File = File(vaultDir(context), "$id.mv")

  private fun thumbFile(context: Context, id: String): File = File(vaultDir(context), "$id.mt")

  fun previewDir(context: Context): File = File(context.cacheDir, "vault_preview").apply { mkdirs() }

  fun clearPreviews(context: Context) {
    File(context.cacheDir, "vault_preview").listFiles()?.forEach { it.delete() }
  }

  fun exists(context: Context): Boolean = File(context.filesDir, "media_vault/vault_index.enc").exists()

  fun isLegacyIndexFormat(context: Context): Boolean {
    val f = File(context.filesDir, "media_vault/vault_index.enc")
    if (!f.exists() || f.length() == 0L) return false
    return FileInputStream(f).use { it.read() != MV_INDEX_FAST_FLAG.toInt() }
  }

  fun createVault(context: Context, password: String): MediaVaultIndex {
    val masterKey = AlienCrypto.randomBytes(32)
    val index = MediaVaultIndex(masterKey = masterKey, entries = emptyList())
    saveIndex(context, index, password)
    return index
  }

  fun unlockVault(context: Context, password: String): MediaVaultIndex {
    val f = indexFile(context)
    if (!f.exists()) throw CryptoException(CryptoErrorKey.FORMAT)
    val raw = f.readBytes()
    val isFast = raw.isNotEmpty() && raw[0] == MV_INDEX_FAST_FLAG
    val cipherBytes = if (isFast) raw.copyOfRange(1, raw.size) else raw
    val rounds = if (isFast) VaultCrypto.VAULT_FAST_KDF_ROUNDS else 600_000
    val jsonStr =
      AlienCrypto.openText(cipherBytes) { salt ->
        AlienCrypto.kdf(password, salt ?: throw CryptoException(CryptoErrorKey.FORMAT), rounds)
      }
    val obj = JSONObject(jsonStr)
    val key = AlienCodec.unb64(obj.getString("masterKey"))
    val arr = obj.getJSONArray("entries")
    val list = ArrayList<MediaVaultEntry>(arr.length())
    for (i in 0 until arr.length()) {
      val item = arr.getJSONObject(i)
      list.add(
        MediaVaultEntry(
          id = item.getString("id"),
          displayName = item.getString("name"),
          mimeType = item.optString("mime", "application/octet-stream"),
          isVideo = item.optBoolean("isVideo", false),
          sizeBytes = item.optLong("size", 0L),
          durationMs = item.optLong("durationMs", 0L),
          addedAt = item.optLong("addedAt", System.currentTimeMillis()),
        ),
      )
    }
    return MediaVaultIndex(masterKey = key, entries = list)
  }

  fun saveIndex(context: Context, index: MediaVaultIndex, password: String) {
    val arr = JSONArray()
    for (e in index.entries) {
      arr.put(
        JSONObject().apply {
          put("id", e.id)
          put("name", e.displayName)
          put("mime", e.mimeType)
          put("isVideo", e.isVideo)
          put("size", e.sizeBytes)
          put("durationMs", e.durationMs)
          put("addedAt", e.addedAt)
        },
      )
    }
    val payload =
      JSONObject().apply {
        put("v", 1)
        put("masterKey", AlienCodec.b64(index.masterKey))
        put("entries", arr)
      }.toString()
    val salt = AlienCrypto.randomBytes(16)
    val derived = AlienCrypto.kdf(password, salt, VaultCrypto.VAULT_FAST_KDF_ROUNDS)
    val sealed = AlienCrypto.sealText(payload, derived, salt)
    val outBytes = byteArrayOf(MV_INDEX_FAST_FLAG) + sealed
    val idx = indexFile(context)
    val tmp = File(idx.parentFile, "vault_index.tmp")
    tmp.writeBytes(outBytes)
    if (idx.exists()) idx.delete()
    if (!tmp.renameTo(idx)) {
      tmp.copyTo(idx, overwrite = true)
      tmp.delete()
    }
  }

  fun importMediaUri(
    context: Context,
    uri: Uri,
    masterKey: ByteArray,
  ): MediaVaultEntry {
    val (rawName, resolvedSize) = FileCryptoEngine.resolveUriMeta(context, uri)
    val safeName = FileCryptoEngine.safeFileName(rawName)
    val mime = context.contentResolver.getType(uri) ?: FileCryptoEngine.guessMime(safeName)
    val isVideo =
      mime.startsWith("video/") ||
        safeName.substringAfterLast('.', "").lowercase() in setOf("mp4", "mov", "mkv", "avi", "webm", "m4v", "3gp")
    val id = UUID.randomUUID().toString()
    val dest = mediaFile(context, id)

    var totalSize = 0L
    val secretSpec = SecretKeySpec(masterKey, "AES")
    val input =
      BufferedInputStream(
        context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("Cannot open media"),
        65536,
      )
    try {
      DataOutputStream(BufferedOutputStream(FileOutputStream(dest), 65536)).use { dos ->
        dos.write(MV_MAGIC)
        val buffer = ByteArray(CHUNK_SIZE)
        var chunkIdx = 0
        var prev: ByteArray? = null

        fun writeChunk(plain: ByteArray, last: Boolean) {
          val iv = AlienCrypto.randomBytes(12)
          val aad =
            byteArrayOf(
              (chunkIdx ushr 24).toByte(),
              (chunkIdx ushr 16).toByte(),
              (chunkIdx ushr 8).toByte(),
              chunkIdx.toByte(),
              if (last) 1 else 0,
            )
          val cipher = Cipher.getInstance("AES/GCM/NoPadding")
          cipher.init(Cipher.ENCRYPT_MODE, secretSpec, GCMParameterSpec(128, iv))
          cipher.updateAAD(aad)
          val enc = cipher.doFinal(plain)
          dos.writeInt(12 + enc.size)
          dos.write(iv)
          dos.write(enc)
          chunkIdx++
        }

        while (true) {
          val read = readFullBuffer(input, buffer)
          if (read <= 0) break
          totalSize += read
          val cur = buffer.copyOf(read)
          if (prev != null) {
            writeChunk(prev, false)
          }
          prev = cur
        }
        writeChunk(prev ?: ByteArray(0), true)
      }
    } catch (e: Exception) {
      dest.delete()
      throw e
    } finally {
      input.close()
    }

    val (thumbBytes, durationMs) = extractThumbnailAndDuration(context, uri, isVideo)
    if (thumbBytes != null) {
      val encThumb = AlienCrypto.sealBytes(thumbBytes, masterKey, null)
      thumbFile(context, id).writeBytes(encThumb)
    }

    return MediaVaultEntry(
      id = id,
      displayName = safeName,
      mimeType = mime,
      isVideo = isVideo,
      sizeBytes = if (totalSize > 0L) totalSize else resolvedSize,
      durationMs = durationMs,
    )
  }

  private fun extractThumbnailAndDuration(
    context: Context,
    uri: Uri,
    isVideo: Boolean,
  ): Pair<ByteArray?, Long> {
    var durationMs = 0L
    val bmp: Bitmap? =
      if (isVideo) {
        val retriever = MediaMetadataRetriever()
        try {
          retriever.setDataSource(context, uri)
          val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
          durationMs = durStr?.toLongOrNull() ?: 0L
          retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: retriever.frameAtTime
        } catch (_: Exception) {
          null
        } finally {
          try {
            retriever.release()
          } catch (_: Exception) {
          }
        }
      } else {
        try {
          val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
          context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
          val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
          var sample = 1
          while (maxSide / sample > 640) sample *= 2
          val opts = BitmapFactory.Options().apply { inSampleSize = sample }
          context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (_: Exception) {
          null
        }
      }

    if (bmp == null) return null to durationMs
    val maxDim = maxOf(bmp.width, bmp.height)
    val scaled =
      if (maxDim > 360) {
        val scale = 360f / maxDim.toFloat()
        Bitmap.createScaledBitmap(
          bmp,
          (bmp.width * scale).toInt().coerceAtLeast(1),
          (bmp.height * scale).toInt().coerceAtLeast(1),
          true,
        )
      } else {
        bmp
      }
    val baos = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, 78, baos)
    if (scaled !== bmp) scaled.recycle()
    bmp.recycle()
    return baos.toByteArray() to durationMs
  }

  fun decryptThumbnailBitmap(context: Context, entryId: String, masterKey: ByteArray): Bitmap? {
    val f = thumbFile(context, entryId)
    if (!f.exists()) return null
    return try {
      val plain = AlienCrypto.openBytes(f.readBytes()) { masterKey }
      BitmapFactory.decodeByteArray(plain, 0, plain.size)
    } catch (_: Exception) {
      null
    }
  }

  fun decryptMediaToFile(
    context: Context,
    entry: MediaVaultEntry,
    masterKey: ByteArray,
    destFile: File,
  ): File {
    val src = mediaFile(context, entry.id)
    val totalLen = src.length()
    if (totalLen < 8L) throw CryptoException(CryptoErrorKey.FORMAT)
    val secretSpec = SecretKeySpec(masterKey, "AES")

    DataInputStream(BufferedInputStream(FileInputStream(src), 65536)).use { dis ->
      val magic = ByteArray(4)
      dis.readFully(magic)
      if (!magic.contentEquals(MV_MAGIC)) throw CryptoException(CryptoErrorKey.FORMAT)
      var bytesRead = 4L
      var chunkIdx = 0

      BufferedOutputStream(FileOutputStream(destFile), 65536).use { out ->
        while (bytesRead < totalLen) {
          val n =
            try {
              dis.readInt()
            } catch (_: EOFException) {
              throw CryptoException(CryptoErrorKey.FORMAT)
            }
          if (n < 12 + 16 || bytesRead + 4L + n > totalLen) {
            throw CryptoException(CryptoErrorKey.FORMAT)
          }
          val iv = ByteArray(12)
          dis.readFully(iv)
          val ct = ByteArray(n - 12)
          dis.readFully(ct)
          bytesRead += 4L + n

          val isLast = bytesRead >= totalLen
          val aad =
            byteArrayOf(
              (chunkIdx ushr 24).toByte(),
              (chunkIdx ushr 16).toByte(),
              (chunkIdx ushr 8).toByte(),
              chunkIdx.toByte(),
              if (isLast) 1 else 0,
            )
          val cipher = Cipher.getInstance("AES/GCM/NoPadding")
          cipher.init(Cipher.DECRYPT_MODE, secretSpec, GCMParameterSpec(128, iv))
          cipher.updateAAD(aad)
          val pt =
            try {
              cipher.doFinal(ct)
            } catch (_: Exception) {
              throw CryptoException(CryptoErrorKey.WRONG_AES)
            }
          out.write(pt)
          chunkIdx++
        }
      }
    }
    return destFile
  }

  fun deleteMediaFiles(context: Context, entryId: String) {
    mediaFile(context, entryId).delete()
    thumbFile(context, entryId).delete()
  }

  fun wipeEntireVault(context: Context) {
    clearPreviews(context)
    File(context.filesDir, "media_vault").listFiles()?.forEach { it.delete() }
  }

  private fun readFullBuffer(stream: BufferedInputStream, buffer: ByteArray): Int {
    var total = 0
    while (total < buffer.size) {
      val n = stream.read(buffer, total, buffer.size - total)
      if (n <= 0) break
      total += n
    }
    return total
  }
}
