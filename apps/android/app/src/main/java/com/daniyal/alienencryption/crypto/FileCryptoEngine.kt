package com.daniyal.alienencryption.crypto

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.PrivateKey
import java.security.PublicKey
import java.util.Calendar
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterInputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class QueuedFolderEntry(
  val relativePath: String,
  val uri: Uri,
  val size: Long,
  val lastModified: Long,
)

data class QueuedFileItem(
  val id: String,
  val displayName: String,
  val baseName: String?,
  val uri: Uri?,
  val size: Long,
  val folderEntries: List<QueuedFolderEntry>? = null,
  val statusMessage: String? = null,
  val isError: Boolean = false,
  val resultFile: File? = null,
  val resultName: String? = null,
  val resultMime: String? = null,
  val resultSize: Long = 0L,
)

data class FileOperationResult(
  val outputFile: File,
  val outputName: String,
  val mimeType: String,
  val outputSize: Long,
)

object FileCryptoEngine {
  private val MAGIC_V1 = "ALF1".toByteArray(StandardCharsets.UTF_8)
  private val MAGIC_V2 = "ALF2".toByteArray(StandardCharsets.UTF_8)

  private const val MAX_FOLDER_BYTES = 500_000_000L
  private const val MAX_FILE_BYTES = 4_000_000_000L
  private const val MAX_ALIEN_BYTES = 30_000_000L
  private const val CHUNK_SIZE = 4 * 1024 * 1024 // 4 MB streaming chunks (compatible with ALF2 framing)

  fun formatSize(bytes: Long): String {
    return when {
      bytes < 1024L -> "$bytes B"
      bytes < 1_048_576L -> String.format("%.1f KB", bytes / 1024.0)
      else -> String.format("%.1f MB", bytes / 1_048_576.0)
    }
  }

  fun safeFileName(raw: String): String {
    val tail = raw.split('/', '\\').lastOrNull() ?: "file"
    val cleaned = tail.replace(Regex("[:*?\"<>|\\x00-\\x1f]"), "_")
    return cleaned.ifEmpty { "file" }
  }

  fun resolveUriMeta(context: Context, uri: Uri): Pair<String, Long> {
    var name: String? = null
    var size = 0L
    try {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
          val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          val si = c.getColumnIndex(OpenableColumns.SIZE)
          if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
          if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
        }
      }
    } catch (_: Exception) {
    }
    val finalName = name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "file"
    if (size <= 0L && uri.scheme == "file") {
      uri.path?.let { p ->
        val f = File(p)
        if (f.exists()) size = f.length()
      }
    }
    return finalName to size
  }

  fun collectFolderEntries(context: Context, treeUri: Uri): Pair<String, List<QueuedFolderEntry>> {
    val rootDoc =
      if (treeUri.scheme == "file") {
        treeUri.path?.let { p -> DocumentFile.fromFile(File(p)) }
      } else {
        try {
          DocumentFile.fromTreeUri(context, treeUri)
        } catch (_: Exception) {
          null
        }
      }
    val rootName = safeFileName(rootDoc?.name ?: "folder")
    val entries = ArrayList<QueuedFolderEntry>()
    if (rootDoc != null) {
      walkDocTree(rootDoc, rootName, entries)
    }
    return rootName to entries
  }

  private fun walkDocTree(dir: DocumentFile, prefix: String, out: MutableList<QueuedFolderEntry>) {
    val children =
      try {
        dir.listFiles()
      } catch (_: Exception) {
        emptyArray()
      }
    for (child in children) {
      val name = child.name ?: continue
      val path = "$prefix/$name"
      if (child.isDirectory) {
        walkDocTree(child, path, out)
      } else if (child.isFile) {
        out.add(
          QueuedFolderEntry(
            relativePath = path,
            uri = child.uri,
            size = child.length().coerceAtLeast(0L),
            lastModified = child.lastModified(),
          ),
        )
      }
    }
  }

  /**
   * Packs a folder's entries into a store-only ZIP matching the HTML `zipStore` format.
   */
  fun writeStoreZip(context: Context, entries: List<QueuedFolderEntry>, destZip: File) {
    val centralDir = ArrayList<ByteArray>(entries.size)
    var offset = 0L
    val buf = ByteArray(65536)
    BufferedOutputStream(FileOutputStream(destZip), 65536).use { out ->
      for (entry in entries) {
        val nameBytes = entry.relativePath.toByteArray(StandardCharsets.UTF_8)
        val crc = CRC32()
        var actualSize = 0L
        context.contentResolver.openInputStream(entry.uri)?.use { input ->
          while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            crc.update(buf, 0, n)
            actualSize += n
          }
        } ?: throw IllegalStateException("Cannot read ${entry.relativePath}")
        if (actualSize > 0xFFFFFFFFL) {
          throw CryptoException(CryptoErrorKey.FOLDER_TOO_BIG)
        }
        val crc32 = crc.value
        val (dosTime, dosDate) = toDosTimeDate(entry.lastModified)

        val lfh = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN).apply {
          putInt(0x04034B50)
          putShort(20)
          putShort(0x0800) // UTF-8 flag
          putShort(0) // STORE
          putShort(dosTime.toShort())
          putShort(dosDate.toShort())
          putInt(crc32.toInt())
          putInt(actualSize.toInt())
          putInt(actualSize.toInt())
          putShort(nameBytes.size.toShort())
          putShort(0)
        }.array()

        out.write(lfh)
        out.write(nameBytes)
        context.contentResolver.openInputStream(entry.uri)?.use { input ->
          while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            out.write(buf, 0, n)
          }
        } ?: throw IllegalStateException("Cannot read ${entry.relativePath}")

        val cdh = ByteBuffer.allocate(46 + nameBytes.size).order(ByteOrder.LITTLE_ENDIAN).apply {
          putInt(0x02014B50)
          putShort(20)
          putShort(20)
          putShort(0x0800)
          putShort(0)
          putShort(dosTime.toShort())
          putShort(dosDate.toShort())
          putInt(crc32.toInt())
          putInt(actualSize.toInt())
          putInt(actualSize.toInt())
          putShort(nameBytes.size.toShort())
          putShort(0)
          putShort(0)
          putShort(0)
          putShort(0)
          putInt(0)
          putInt(offset.toInt())
          put(nameBytes)
        }.array()
        centralDir.add(cdh)
        offset += 30L + nameBytes.size + actualSize
      }

      var cdSize = 0L
      for (cd in centralDir) {
        out.write(cd)
        cdSize += cd.size
      }

      val eocd = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN).apply {
        putInt(0x06054B50)
        putShort(0)
        putShort(0)
        putShort(entries.size.toShort())
        putShort(entries.size.toShort())
        putInt(cdSize.toInt())
        putInt(offset.toInt())
        putShort(0)
      }.array()
      out.write(eocd)
    }
  }

  private fun toDosTimeDate(millis: Long): Pair<Int, Int> {
    val cal = Calendar.getInstance().apply {
      timeInMillis = if (millis > 0L) millis else System.currentTimeMillis()
    }
    val year = (cal.get(Calendar.YEAR) - 1980).coerceAtLeast(0)
    val month = cal.get(Calendar.MONTH) + 1
    val day = cal.get(Calendar.DAY_OF_MONTH)
    val hour = cal.get(Calendar.HOUR_OF_DAY)
    val min = cal.get(Calendar.MINUTE)
    val sec = cal.get(Calendar.SECOND) shr 1
    val dosTime = (hour shl 11) or (min shl 5) or sec
    val dosDate = (year shl 9) or (month shl 5) or day
    return dosTime to dosDate
  }

  fun encryptQueuedItem(
    context: Context,
    item: QueuedFileItem,
    workDir: File,
    mode: EncryptionMode,
    keyInput: String,
    rsaPub: PublicKey?,
    alien: Boolean,
    compress: Boolean,
  ): FileOperationResult {
    val isDir = item.folderEntries != null
    if (isDir && item.size > MAX_FOLDER_BYTES) throw CryptoException(CryptoErrorKey.FOLDER_TOO_BIG)
    if (item.size > MAX_FILE_BYTES) throw CryptoException(CryptoErrorKey.FILE_TOO_BIG)
    if (alien && item.size > MAX_ALIEN_BYTES) throw CryptoException(CryptoErrorKey.ALIEN_TOO_BIG)

    val trimmedKey = keyInput.trim()
    val m: Int
    val key: ByteArray
    val head: ByteArray

    if (mode == EncryptionMode.RSA) {
      val pub = rsaPub ?: throw CryptoException(CryptoErrorKey.ADD_PUB)
      m = 1
      key = AlienCrypto.randomBytes(32)
      val w = AlienCrypto.rsaEncryptKey(pub, key)
      head = AlienCodec.cat(byteArrayOf(1, (w.size ushr 8).toByte(), (w.size and 0xFF).toByte()), w)
    } else if (AlienCodec.isHexKey(trimmedKey)) {
      m = 0
      key = AlienCodec.unhex(trimmedKey)
      head = byteArrayOf(0)
    } else {
      if (trimmedKey.isEmpty()) throw CryptoException(CryptoErrorKey.ENTER_KEY)
      m = 2
      val salt = AlienCrypto.randomBytes(16)
      key = AlienCrypto.kdf(trimmedKey, salt)
      head = AlienCodec.cat(byteArrayOf(2), salt)
    }

    val secretSpec = SecretKeySpec(key, "AES")
    val header = AlienCodec.cat(MAGIC_V2, head, byteArrayOf(if (compress) 1 else 0))

    val tempZipFile = if (isDir) File(workDir, "${item.id}_src.zip") else null
    val binFile = File(workDir, "${item.id}_bin.enc")
    val finalName =
      if (alien) "${item.baseName ?: item.displayName}.enc.alien"
      else "${item.baseName ?: item.displayName}.enc"
    val finalFile = File(workDir, "${item.id}_$finalName")

    try {
      val inputStream: InputStream
      val sourceFileName: String
      if (isDir) {
        writeStoreZip(context, item.folderEntries, tempZipFile!!)
        inputStream = BufferedInputStream(FileInputStream(tempZipFile), 65536)
        sourceFileName = "${item.baseName ?: item.displayName}.zip"
      } else {
        val uri = item.uri ?: throw IllegalStateException("Missing file URI")
        inputStream =
          BufferedInputStream(
            context.contentResolver.openInputStream(uri)
              ?: throw IllegalStateException("Cannot open ${item.displayName}"),
            65536,
          )
        sourceFileName = item.displayName
      }

      val effectiveStream: InputStream =
        if (compress) DeflaterInputStream(inputStream, Deflater(Deflater.DEFAULT_COMPRESSION, true))
        else inputStream

      DataOutputStream(BufferedOutputStream(FileOutputStream(binFile), 65536)).use { dos ->
        dos.write(header)
        var chunkIdx = 0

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
          val totalLen = 12 + enc.size
          dos.writeInt(totalLen)
          dos.write(iv)
          dos.write(enc)
          chunkIdx++
        }

        val nameBytes = sourceFileName.toByteArray(StandardCharsets.UTF_8)
        val namePayload =
          AlienCodec.cat(
            byteArrayOf((nameBytes.size ushr 8).toByte(), (nameBytes.size and 0xFF).toByte()),
            nameBytes,
          )
        writeChunk(namePayload, false)

        effectiveStream.use { stream ->
          val buffer = ByteArray(CHUNK_SIZE)
          var prev: ByteArray? = null
          while (true) {
            val read = readFullChunk(stream, buffer)
            if (read <= 0) break
            val cur = buffer.copyOf(read)
            if (prev != null) {
              writeChunk(prev, false)
            }
            prev = cur
          }
          writeChunk(prev ?: ByteArray(0), true)
        }
      }

      if (alien) {
        val binBytes = binFile.readBytes()
        if (binBytes.size > MAX_ALIEN_BYTES + 1024 * 1024) {
          throw CryptoException(CryptoErrorKey.ALIEN_TOO_BIG)
        }
        val alienText = AlienCodec.gEnc(binBytes)
        finalFile.writeText(alienText, StandardCharsets.UTF_8)
        binFile.delete()
        return FileOperationResult(finalFile, finalName, "text/plain", finalFile.length())
      } else {
        if (finalFile.exists()) finalFile.delete()
        if (!binFile.renameTo(finalFile)) {
          binFile.copyTo(finalFile, overwrite = true)
          binFile.delete()
        }
        return FileOperationResult(finalFile, finalName, "application/octet-stream", finalFile.length())
      }
    } finally {
      tempZipFile?.delete()
    }
  }

  private fun readFullChunk(stream: InputStream, buffer: ByteArray): Int {
    var total = 0
    while (total < buffer.size) {
      val n = stream.read(buffer, total, buffer.size - total)
      if (n <= 0) break
      total += n
    }
    return total
  }

  fun decryptQueuedItem(
    context: Context,
    item: QueuedFileItem,
    workDir: File,
    mode: EncryptionMode,
    keyInput: String,
    rsaPriv: PrivateKey?,
  ): FileOperationResult {
    if (item.folderEntries != null) throw CryptoException(CryptoErrorKey.FORMAT)
    val uri = item.uri ?: throw IllegalStateException("Missing file URI")

    val head4 = ByteArray(4)
    val headRead =
      context.contentResolver.openInputStream(uri)?.use { readFullChunk(it, head4) }
        ?: throw IllegalStateException("Cannot open ${item.displayName}")

    val tempBinFile = File(workDir, "${item.id}_dec_src.bin")
    val sourceFile: File
    val deleteSourceAfter: Boolean

    if (headRead == 4 && (head4.contentEquals(MAGIC_V2) || head4.contentEquals(MAGIC_V1))) {
      context.contentResolver.openInputStream(uri)?.use { input ->
        FileOutputStream(tempBinFile).use { output -> input.copyTo(output) }
      }
      sourceFile = tempBinFile
      deleteSourceAfter = true
    } else {
      val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw CryptoException(CryptoErrorKey.FORMAT)
      val text = try {
        String(rawBytes, StandardCharsets.UTF_8)
      } catch (_: Exception) {
        ""
      }
      if (!AlienCodec.isG(text)) throw CryptoException(CryptoErrorKey.FORMAT)
      val decoded = AlienCodec.gDec(text)
      if (decoded.size < 5) throw CryptoException(CryptoErrorKey.FORMAT)
      tempBinFile.writeBytes(decoded)
      sourceFile = tempBinFile
      deleteSourceAfter = true
    }

    try {
      val magic = ByteArray(4)
      FileInputStream(sourceFile).use { it.read(magic) }
      return when {
        magic.contentEquals(MAGIC_V2) -> decryptAlf2(sourceFile, item.id, workDir, mode, keyInput, rsaPriv)
        magic.contentEquals(MAGIC_V1) -> decryptAlf1(sourceFile.readBytes(), item.id, workDir, mode, keyInput, rsaPriv)
        else -> throw CryptoException(CryptoErrorKey.FORMAT)
      }
    } finally {
      if (deleteSourceAfter) tempBinFile.delete()
    }
  }

  private fun decryptAlf1(
    b: ByteArray,
    id: String,
    workDir: File,
    mode: EncryptionMode,
    keyInput: String,
    rsaPriv: PrivateKey?,
  ): FileOperationResult {
    if (b.size < 6) throw CryptoException(CryptoErrorKey.FORMAT)
    val m = b[4].toInt() and 0xFF
    if (m == 1 && mode == EncryptionMode.AES) throw CryptoException(CryptoErrorKey.RSA_IN_AES)
    if (m == 0 && mode == EncryptionMode.RSA) throw CryptoException(CryptoErrorKey.AES_IN_RSA)
    if (m > 1) throw CryptoException(CryptoErrorKey.FORMAT)

    var p = 5
    var rsaWrappedKey: ByteArray? = null
    if (m == 1) {
      if (b.size < 7) throw CryptoException(CryptoErrorKey.FORMAT)
      val l = ((b[5].toInt() and 0xFF) shl 8) or (b[6].toInt() and 0xFF)
      if (b.size < 7 + l) throw CryptoException(CryptoErrorKey.FORMAT)
      val priv = rsaPriv ?: throw CryptoException(CryptoErrorKey.ADD_PRIV)
      rsaWrappedKey =
        try {
          AlienCrypto.rsaDecryptKey(priv, b.copyOfRange(7, 7 + l))
        } catch (_: Exception) {
          throw CryptoException(CryptoErrorKey.WRONG_RSA)
        }
      p = 7 + l
    }

    val pt =
      AlienCrypto.openBytes(b.copyOfRange(p, b.size)) { salt ->
        if (m == 1) {
          rsaWrappedKey!!
        } else {
          val k = keyInput.trim()
          when {
            salt != null -> AlienCrypto.kdf(k, salt)
            AlienCodec.isHexKey(k) -> AlienCodec.unhex(k)
            else -> throw CryptoException(CryptoErrorKey.LEGACY)
          }
        }
      }
    if (pt.size < 2) throw CryptoException(CryptoErrorKey.FORMAT)
    val nl = ((pt[0].toInt() and 0xFF) shl 8) or (pt[1].toInt() and 0xFF)
    if (pt.size < 2 + nl) throw CryptoException(CryptoErrorKey.FORMAT)
    val fileName = safeFileName(String(pt, 2, nl, StandardCharsets.UTF_8))
    val outFile = File(workDir, "${id}_$fileName")
    FileOutputStream(outFile).use { it.write(pt, 2 + nl, pt.size - (2 + nl)) }
    return FileOperationResult(outFile, fileName, guessMime(fileName), outFile.length())
  }

  private fun decryptAlf2(
    sourceFile: File,
    id: String,
    workDir: File,
    mode: EncryptionMode,
    keyInput: String,
    rsaPriv: PrivateKey?,
  ): FileOperationResult {
    val totalLen = sourceFile.length()
    if (totalLen < 10) throw CryptoException(CryptoErrorKey.FORMAT)

    DataInputStream(BufferedInputStream(FileInputStream(sourceFile), 65536)).use { dis ->
      val magic = ByteArray(4)
      dis.readFully(magic)
      val m = dis.readUnsignedByte()
      if (m == 1 && mode == EncryptionMode.AES) throw CryptoException(CryptoErrorKey.RSA_IN_AES)
      if (m != 1 && mode == EncryptionMode.RSA) throw CryptoException(CryptoErrorKey.AES_IN_RSA)
      if (m > 2) throw CryptoException(CryptoErrorKey.FORMAT)

      var bytesRead = 5L
      val key: ByteArray =
        when (m) {
          1 -> {
            val l = dis.readUnsignedShort()
            bytesRead += 2L + l
            val wrapped = ByteArray(l)
            dis.readFully(wrapped)
            val priv = rsaPriv ?: throw CryptoException(CryptoErrorKey.ADD_PRIV)
            try {
              AlienCrypto.rsaDecryptKey(priv, wrapped)
            } catch (_: Exception) {
              throw CryptoException(CryptoErrorKey.WRONG_RSA)
            }
          }
          2 -> {
            val salt = ByteArray(16)
            dis.readFully(salt)
            bytesRead += 16L
            AlienCrypto.kdf(keyInput.trim(), salt)
          }
          else -> {
            val k = keyInput.trim()
            if (!AlienCodec.isHexKey(k)) throw CryptoException(CryptoErrorKey.WRONG_AES)
            AlienCodec.unhex(k)
          }
        }

      val zipFlag = dis.readUnsignedByte() != 0
      bytesRead += 1L
      val secretSpec = SecretKeySpec(key, "AES")

      val rawOutFile = File(workDir, "${id}_raw.tmp")
      var chunkIdx = 0
      var outName = "file"

      try {
        BufferedOutputStream(FileOutputStream(rawOutFile), 65536).use { rawOut ->
          while (bytesRead < totalLen) {
            val n: Int =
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

            if (chunkIdx == 0) {
              if (pt.size < 2) throw CryptoException(CryptoErrorKey.FORMAT)
              val nl = ((pt[0].toInt() and 0xFF) shl 8) or (pt[1].toInt() and 0xFF)
              if (pt.size < 2 + nl) throw CryptoException(CryptoErrorKey.FORMAT)
              outName = safeFileName(String(pt, 2, nl, StandardCharsets.UTF_8))
            } else {
              rawOut.write(pt)
            }
            chunkIdx++
          }
        }

        if (chunkIdx < 2) throw CryptoException(CryptoErrorKey.FORMAT)

        val finalFile = File(workDir, "${id}_$outName")
        if (zipFlag) {
          val inflater = Inflater(true)
          try {
            InflaterInputStream(BufferedInputStream(FileInputStream(rawOutFile), 65536), inflater).use { inf ->
              BufferedOutputStream(FileOutputStream(finalFile), 65536).use { out ->
                inf.copyTo(out)
              }
            }
          } finally {
            inflater.end()
            rawOutFile.delete()
          }
        } else {
          if (finalFile.exists()) finalFile.delete()
          if (!rawOutFile.renameTo(finalFile)) {
            rawOutFile.copyTo(finalFile, overwrite = true)
            rawOutFile.delete()
          }
        }
        return FileOperationResult(finalFile, outName, guessMime(outName), finalFile.length())
      } catch (e: Exception) {
        rawOutFile.delete()
        throw e
      }
    }
  }

  fun guessMime(fileName: String): String {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return when (ext) {
      "txt", "md", "csv", "alien" -> "text/plain"
      "pem", "key" -> "application/x-pem-file"
      "pdf" -> "application/pdf"
      "zip" -> "application/zip"
      "png" -> "image/png"
      "jpg", "jpeg" -> "image/jpeg"
      "webp" -> "image/webp"
      "mp4" -> "video/mp4"
      "mp3" -> "audio/mpeg"
      else -> "application/octet-stream"
    }
  }
}
