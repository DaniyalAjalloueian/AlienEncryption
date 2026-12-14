package com.daniyal.alienencryption.crypto

import android.util.Base64
import java.nio.charset.StandardCharsets

enum class CryptoErrorKey {
  FORMAT,
  RSA_IN_AES,
  AES_IN_RSA,
  LEGACY,
  WRONG_AES,
  WRONG_RSA,
  INVALID_KEY,
  NOT_PUBLIC_KEY,
  NOT_PRIVATE_KEY,
  CONVERT_PKCS8,
  ENTER_KEY,
  TYPE_MSG,
  ADD_PUB,
  PASTE_MSG,
  ADD_PRIV,
  MAKE_OFFER_FIRST,
  ADD_FILES,
  FOLDER_TOO_BIG,
  FILE_TOO_BIG,
  ALIEN_TOO_BIG,
}

class CryptoException(
  val errorKey: CryptoErrorKey,
  val clearResult: Boolean = false,
  val focusTarget: String? = null,
) : Exception(errorKey.name)

object AlienCodec {
  const val G_STRING =
    "ꗃꘘꖙꕷꔠꓴꒀꑊꐻꏫꎻꍡꌷꋗꊡꉣꈦꇵꆟꅢꄯꃒꂵꁰꀫ꒻꒺꒴꒱꒭꒩꒡ꔕꔻꕅꕻꖝꖵꗋꗵ꘍꘦ꙌꙬꚐꚶꛗ꛺꜏ꜰꝃꝰ꞉Ꞿꟷꠃ꠱ꡍ꡺ꢕꢽꣲꤌꤧꥃꥬꦇꦶ꧕ꧾꨑ꨼ꩢꪄꪱꫂꫨꬍꬵꭄꭲꭿ꯱꯿ힼힺힸힶힴힲힰ힮힬힪힨힦힤힢힠힞힜힚힘힖힔힒힐힎힌힊히힆힄힂힀ힾ꿾꿼꿺꿸꿶꿴꿲꿰꿮꿬꿪꿨꿦꿤꿢꿠꿞꿜꿚꿘꿖꿔꿒꿐꿎꿌꿊꿈꿆꿄꿂꿀꾾꾼꾺꾸꾶꾴꾲꾰꾮꾬꾪꾨꾦꾤꾢꾠꾞꾜꾚꾘꾖꾔꾒꾐꾎꾌꾊꾈꾆꾄꾂꾀껾껼껺껸껶껴껲껰껮껬껪껨껦껤껢껠껞껜껚께껖껔껒껐껎껌껊껈껆껄껂껀꺾꺼꺺꺸꺶꺴꺲꺰꺮꺬꺪꺨꺦꺤꺢꺠꺞꺜꺚꺘꺖꺔꺒꺐꺎꺌꺊꺈꺆꺄꺂꺀꽾꽼꽺꽸꽶꽴꽲꽰꽮꽬꽪꽨"
  const val SEP_STRING = "꧁꧂꧃꧄꧅꧆꧇꧈"

  val G: CharArray = G_STRING.toCharArray()
  val SEP: CharArray = SEP_STRING.toCharArray()
  val R: Map<Char, Int> = G.mapIndexed { index, c -> c to index }.toMap()

  private val hexRegex = Regex("^[0-9a-fA-F]{64}$")
  private val base64LikeRegex = Regex("^[A-Za-z0-9+/=\\s]{60,}$")
  private val base64LooseRegex = Regex("^[A-Za-z0-9+/=\\s]+$")

  fun sh(i: Int): Int = (i * 7 + 13) % 37

  fun gEnc(bytes: ByteArray): String {
    val sb = StringBuilder(bytes.size + bytes.size / 8 + 4)
    var s = 0
    for (i in bytes.indices) {
      val v = bytes[i].toInt() and 0xFF
      sb.append(G[(v + sh(i)) and 255])
      if ((i + 1) % 8 == 0) {
        sb.append(SEP[s++ % 8])
      }
    }
    return sb.toString()
  }

  fun gDec(text: String): ByteArray {
    val out = ArrayList<Byte>(text.length)
    var i = 0
    for (c in text) {
      val v = R[c]
      if (v != null) {
        out.add(((v - sh(i++) + 256) and 255).toByte())
      }
    }
    return out.toByteArray()
  }

  fun isG(text: String): Boolean {
    for (c in text) {
      if (R.containsKey(c)) return true
    }
    return false
  }

  fun looksLikeCipher(text: String): Boolean {
    val trimmed = text.trim()
    return trimmed.length > 20 && (isG(trimmed) || base64LikeRegex.matches(trimmed))
  }

  fun detectKxFormat(text: String): Boolean? {
    val trimmed = text.trim()
    if (trimmed.length < 20) return null
    if (isG(trimmed)) return true
    if (base64LooseRegex.matches(trimmed)) return false
    return null
  }

  fun isHexKey(key: String): Boolean = hexRegex.matches(key)

  fun hex(bytes: ByteArray): String {
    val chars = CharArray(bytes.size * 2)
    val hexDigits = "0123456789abcdef"
    for (i in bytes.indices) {
      val v = bytes[i].toInt() and 0xFF
      chars[i * 2] = hexDigits[v ushr 4]
      chars[i * 2 + 1] = hexDigits[v and 0x0F]
    }
    return String(chars)
  }

  fun unhex(hexStr: String): ByteArray {
    val clean = hexStr.trim()
    val len = clean.length / 2
    val out = ByteArray(len)
    for (i in 0 until len) {
      out[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
    }
    return out
  }

  fun b64(bytes: ByteArray): String {
    return try {
      Base64.encodeToString(bytes, Base64.NO_WRAP)
    } catch (_: RuntimeException) {
      java.util.Base64.getEncoder().encodeToString(bytes)
    }
  }

  fun unb64(str: String): ByteArray {
    return try {
      Base64.decode(str, Base64.DEFAULT)
    } catch (_: RuntimeException) {
      java.util.Base64.getDecoder().decode(str)
    }
  }

  fun pack(raw: ByteArray, alien: Boolean): String {
    val encoded = b64(raw)
    return if (alien) gEnc(encoded.toByteArray(StandardCharsets.UTF_8)) else encoded
  }

  fun unpack(text: String): ByteArray {
    val trimmed = text.trim()
    return try {
      val b64Str =
        if (isG(trimmed)) {
          String(gDec(trimmed), StandardCharsets.UTF_8)
        } else {
          trimmed.replace(Regex("\\s+"), "")
        }
      if (b64Str.isEmpty()) throw IllegalArgumentException("Empty")
      unb64(b64Str)
    } catch (_: Exception) {
      throw CryptoException(CryptoErrorKey.FORMAT, clearResult = true)
    }
  }

  fun cat(vararg arrays: ByteArray): ByteArray {
    val total = arrays.sumOf { it.size }
    val out = ByteArray(total)
    var pos = 0
    for (arr in arrays) {
      System.arraycopy(arr, 0, out, pos, arr.size)
      pos += arr.size
    }
    return out
  }
}
