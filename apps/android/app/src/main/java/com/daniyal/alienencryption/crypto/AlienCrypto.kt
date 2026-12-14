package com.daniyal.alienencryption.crypto

import org.json.JSONObject
import java.math.BigInteger
import java.nio.charset.StandardCharsets
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPrivateCrtKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.security.spec.MGF1ParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAKeyGenParameterSpec
import java.security.spec.RSAPublicKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

enum class EncryptionMode(val id: String) {
  AES("aes"),
  RSA("rsa"),
  KX("kx"),
}

data class RsaKeyPairResult(
  val publicKey: PublicKey,
  val privateKey: PrivateKey,
  val publicPem: String,
  val privatePem: String,
)

data class ParsedPrivateKey(
  val privateKey: PrivateKey,
  val derivedPublicKey: PublicKey?,
  val derivedPublicPem: String?,
)

data class EncryptTextResult(
  val output: String,
  val algorithmLabel: String,
)

data class KxOfferState(
  val ecPrivateKey: ECPrivateKey,
  val mlKemSecretKey: ByteArray?,
  val offerBytes: ByteArray,
  val offerEncoded: String,
)

data class KxResult(
  val sharedSecret: ByteArray,
  val checkCode: String,
  val isHybrid: Boolean,
  val replyEncoded: String = "",
)

object AlienCrypto {
  private val rng = SecureRandom()
  private val oaepSpec =
    OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT)

  fun randomBytes(count: Int): ByteArray = ByteArray(count).also { rng.nextBytes(it) }

  fun kdf(passphrase: String, salt: ByteArray): ByteArray = kdf(passphrase, salt, 600_000)

  fun kdf(passphrase: String, salt: ByteArray, iterations: Int): ByteArray {
    val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
    val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, 256)
    return try {
      factory.generateSecret(spec).encoded
    } finally {
      spec.clearPassword()
    }
  }

  fun sealBytes(plain: ByteArray, key: ByteArray, salt: ByteArray? = null): ByteArray {
    val iv = randomBytes(12)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
    val encrypted = cipher.doFinal(plain)
    val flag = if (salt != null) 2.toByte() else 0.toByte()
    return AlienCodec.cat(
      byteArrayOf(flag),
      salt ?: ByteArray(0),
      iv,
      encrypted,
    )
  }

  fun sealText(text: String, key: ByteArray, salt: ByteArray? = null): ByteArray =
    sealBytes(text.toByteArray(StandardCharsets.UTF_8), key, salt)

  fun openBytes(data: ByteArray, keyFor: (ByteArray?) -> ByteArray): ByteArray {
    if (data.size < 29) {
      throw CryptoException(CryptoErrorKey.FORMAT, clearResult = true)
    }
    val flag = data[0].toInt() and 0xFF
    if (flag > 3) {
      throw CryptoException(
        if (flag == 123) CryptoErrorKey.RSA_IN_AES else CryptoErrorKey.FORMAT,
        clearResult = true,
      )
    }
    var p = 1
    var salt: ByteArray? = null
    if ((flag and 2) != 0) {
      if (data.size < 1 + 16 + 12 + 16) {
        throw CryptoException(CryptoErrorKey.FORMAT, clearResult = true)
      }
      salt = data.copyOfRange(1, 17)
      p = 17
    }
    val iv = data.copyOfRange(p, p + 12)
    val key = keyFor(salt)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
    return try {
      cipher.doFinal(data, p + 12, data.size - (p + 12))
    } catch (_: Exception) {
      throw CryptoException(CryptoErrorKey.WRONG_AES, clearResult = true)
    }
  }

  fun openText(data: ByteArray, keyFor: (ByteArray?) -> ByteArray): String =
    String(openBytes(data, keyFor), StandardCharsets.UTF_8)

  fun encryptMessage(
    plainText: String,
    mode: EncryptionMode,
    keyInput: String,
    rsaPub: PublicKey?,
    alienScript: Boolean,
  ): EncryptTextResult {
    if (plainText.isBlank()) throw CryptoException(CryptoErrorKey.TYPE_MSG, focusTarget = "inp")
    val raw: ByteArray
    val how: String
    if (mode == EncryptionMode.AES) {
      val k = keyInput.trim()
      if (k.isEmpty()) throw CryptoException(CryptoErrorKey.ENTER_KEY, focusTarget = "key")
      how = "AES-256-GCM"
      raw =
        if (AlienCodec.isHexKey(k)) {
          sealText(plainText, AlienCodec.unhex(k), null)
        } else {
          val salt = randomBytes(16)
          sealText(plainText, kdf(k, salt), salt)
        }
    } else {
      if (rsaPub == null) throw CryptoException(CryptoErrorKey.ADD_PUB, focusTarget = "pub")
      how = "RSA-2048 + AES-256-GCM"
      val aesKey = randomBytes(32)
      val wrapped = rsaEncryptKey(rsaPub, aesKey)
      val sealed = sealText(plainText, aesKey, null)
      val json = JSONObject().apply {
        put("k", AlienCodec.b64(wrapped))
        put("d", AlienCodec.b64(sealed))
      }
      raw = json.toString().toByteArray(StandardCharsets.UTF_8)
    }
    return EncryptTextResult(AlienCodec.pack(raw, alienScript), how)
  }

  fun decryptMessage(
    cipherText: String,
    mode: EncryptionMode,
    keyInput: String,
    rsaPriv: PrivateKey?,
  ): String {
    if (cipherText.isBlank()) throw CryptoException(CryptoErrorKey.PASTE_MSG, focusTarget = "inp")
    if (mode == EncryptionMode.AES) {
      val k = keyInput.trim()
      if (k.isEmpty()) throw CryptoException(CryptoErrorKey.ENTER_KEY, focusTarget = "key")
      val d = AlienCodec.unpack(cipherText)
      return openText(d) { salt ->
        when {
          salt != null -> kdf(k, salt)
          AlienCodec.isHexKey(k) -> AlienCodec.unhex(k)
          else -> throw CryptoException(CryptoErrorKey.LEGACY, clearResult = true, focusTarget = "key")
        }
      }
    } else {
      if (rsaPriv == null) throw CryptoException(CryptoErrorKey.ADD_PRIV, focusTarget = "priv")
      val d = AlienCodec.unpack(cipherText)
      val kB64: String
      val dB64: String
      try {
        val json = JSONObject(String(d, StandardCharsets.UTF_8))
        kB64 = json.optString("k", "")
        dB64 = json.optString("d", "")
        if (kB64.isEmpty() || dB64.isEmpty()) throw IllegalArgumentException()
      } catch (_: Exception) {
        val isAesMsg = d.isNotEmpty() && (d[0].toInt() and 0xFF) <= 3
        throw CryptoException(
          if (isAesMsg) CryptoErrorKey.AES_IN_RSA else CryptoErrorKey.FORMAT,
          clearResult = true,
        )
      }
      val key =
        try {
          rsaDecryptKey(rsaPriv, AlienCodec.unb64(kB64))
        } catch (_: Exception) {
          throw CryptoException(CryptoErrorKey.WRONG_RSA, clearResult = true)
        }
      return openText(AlienCodec.unb64(dB64)) { key }
    }
  }

  // ---------------- RSA-2048 OAEP SHA-256 ----------------

  fun pemEncode(der: ByteArray, label: String): String {
    val b64 = AlienCodec.b64(der)
    val lines = b64.chunked(64).joinToString("\n")
    return "-----BEGIN $label-----\n$lines\n-----END $label-----"
  }

  fun pemDecode(text: String, label: String): ByteArray? {
    val regex = Regex("-----BEGIN $label-----([\\s\\S]*?)-----END $label-----")
    val match = regex.find(text) ?: return null
    val body = match.groupValues[1].replace(Regex("\\s+"), "")
    return AlienCodec.unb64(body)
  }

  fun generateRsa2048(): RsaKeyPairResult {
    val gen = KeyPairGenerator.getInstance("RSA")
    gen.initialize(RSAKeyGenParameterSpec(2048, RSAKeyGenParameterSpec.F4), rng)
    val kp = gen.generateKeyPair()
    return RsaKeyPairResult(
      publicKey = kp.public,
      privateKey = kp.private,
      publicPem = pemEncode(kp.public.encoded, "PUBLIC KEY"),
      privatePem = pemEncode(kp.private.encoded, "PRIVATE KEY"),
    )
  }

  fun parsePublicKeyPem(pemText: String): PublicKey? {
    val trimmed = pemText.trim()
    if (trimmed.isEmpty()) return null
    val der = pemDecode(trimmed, "PUBLIC KEY") ?: throw CryptoException(CryptoErrorKey.NOT_PUBLIC_KEY)
    return try {
      KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der))
    } catch (_: Exception) {
      throw CryptoException(CryptoErrorKey.INVALID_KEY)
    }
  }

  fun parsePrivateKeyPem(pemText: String, currentPubText: String): ParsedPrivateKey? {
    val trimmed = pemText.trim()
    if (trimmed.isEmpty()) return null
    val der =
      pemDecode(trimmed, "PRIVATE KEY")
        ?: if (trimmed.contains("RSA PRIVATE")) {
          throw CryptoException(CryptoErrorKey.CONVERT_PKCS8)
        } else {
          throw CryptoException(CryptoErrorKey.NOT_PRIVATE_KEY)
        }
    val priv =
      try {
        KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(der))
      } catch (_: Exception) {
        throw CryptoException(CryptoErrorKey.INVALID_KEY)
      }
    var derivedPub: PublicKey? = null
    var derivedPem: String? = null
    if (currentPubText.trim().isEmpty()) {
      val pubSpec =
        if (priv is RSAPrivateCrtKey) {
          RSAPublicKeySpec(priv.modulus, priv.publicExponent)
        } else {
          extractRsaPublicSpecFromPkcs8(der)
        }
      if (pubSpec != null) {
        derivedPub = KeyFactory.getInstance("RSA").generatePublic(pubSpec)
        derivedPem = pemEncode(derivedPub.encoded, "PUBLIC KEY")
      }
    }
    return ParsedPrivateKey(priv, derivedPub, derivedPem)
  }

  private fun extractRsaPublicSpecFromPkcs8(pkcs8: ByteArray): RSAPublicKeySpec? {
    return try {
      var pos = 0
      fun readLen(buf: ByteArray): Int {
        val b = buf[pos++].toInt() and 0xFF
        if ((b and 0x80) == 0) return b
        val numBytes = b and 0x7F
        var len = 0
        for (i in 0 until numBytes) {
          len = (len shl 8) or (buf[pos++].toInt() and 0xFF)
        }
        return len
      }
      if (pkcs8[pos++].toInt() != 0x30) return null // PrivateKeyInfo SEQ
      readLen(pkcs8)
      if (pkcs8[pos++].toInt() != 0x02) return null // version
      val verLen = readLen(pkcs8)
      pos += verLen
      if (pkcs8[pos++].toInt() != 0x30) return null // AlgorithmIdentifier SEQ
      val algLen = readLen(pkcs8)
      pos += algLen
      if (pkcs8[pos++].toInt() != 0x04) return null // privateKey OCTET STRING
      val innerLen = readLen(pkcs8)
      val inner = pkcs8.copyOfRange(pos, pos + innerLen)
      pos = 0
      if (inner[pos++].toInt() != 0x30) return null // RSAPrivateKey SEQ
      readLen(inner)
      if (inner[pos++].toInt() != 0x02) return null // version
      val innerVerLen = readLen(inner)
      pos += innerVerLen
      if (inner[pos++].toInt() != 0x02) return null // modulus
      val nLen = readLen(inner)
      val n = BigInteger(1, inner.copyOfRange(pos, pos + nLen))
      pos += nLen
      if (inner[pos++].toInt() != 0x02) return null // publicExponent
      val eLen = readLen(inner)
      val e = BigInteger(1, inner.copyOfRange(pos, pos + eLen))
      RSAPublicKeySpec(n, e)
    } catch (_: Exception) {
      null
    }
  }

  fun fingerprint(pub: PublicKey): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(pub.encoded)
    return AlienCodec.hex(digest).substring(0, 32).chunked(4).joinToString(" ")
  }

  fun rsaEncryptKey(pub: PublicKey, aesKey: ByteArray): ByteArray {
    val cipher = Cipher.getInstance("RSA/ECB/OAEPPadding")
    cipher.init(Cipher.ENCRYPT_MODE, pub, oaepSpec)
    return cipher.doFinal(aesKey)
  }

  fun rsaDecryptKey(priv: PrivateKey, wrapped: ByteArray): ByteArray {
    val cipher = Cipher.getInstance("RSA/ECB/OAEPPadding")
    cipher.init(Cipher.DECRYPT_MODE, priv, oaepSpec)
    return cipher.doFinal(wrapped)
  }

  // ---------------- Key Exchange: ECDH P-256 + ML-KEM-768 ----------------

  private fun p256Spec(): ECParameterSpec {
    val params = AlgorithmParameters.getInstance("EC")
    params.init(ECGenParameterSpec("secp256r1"))
    return params.getParameterSpec(ECParameterSpec::class.java)
  }

  private fun generateEcP256(): Pair<ECPrivateKey, ByteArray> {
    val gen = KeyPairGenerator.getInstance("EC")
    gen.initialize(ECGenParameterSpec("secp256r1"), rng)
    val kp = gen.generateKeyPair()
    val priv = kp.private as ECPrivateKey
    val pub = kp.public as ECPublicKey
    val raw = encodeEcPointUncompressed(pub)
    return priv to raw
  }

  fun encodeEcPointUncompressed(pub: ECPublicKey): ByteArray {
    val x = toFixed32(pub.w.affineX)
    val y = toFixed32(pub.w.affineY)
    return AlienCodec.cat(byteArrayOf(0x04), x, y)
  }

  private fun toFixed32(bi: BigInteger): ByteArray {
    val bytes = bi.toByteArray()
    val out = ByteArray(32)
    if (bytes.size >= 32) {
      System.arraycopy(bytes, bytes.size - 32, out, 0, 32)
    } else {
      System.arraycopy(bytes, 0, out, 32 - bytes.size, bytes.size)
    }
    return out
  }

  private fun decodeEcPublicKey(raw65: ByteArray): ECPublicKey {
    if (raw65.size != 65 || raw65[0] != 0x04.toByte()) {
      throw CryptoException(CryptoErrorKey.FORMAT)
    }
    val x = BigInteger(1, raw65.copyOfRange(1, 33))
    val y = BigInteger(1, raw65.copyOfRange(33, 65))
    val spec = ECPublicKeySpec(ECPoint(x, y), p256Spec())
    return KeyFactory.getInstance("EC").generatePublic(spec) as ECPublicKey
  }

  private fun ecdhSecret(priv: ECPrivateKey, peerRaw65: ByteArray): ByteArray {
    val peerPub = decodeEcPublicKey(peerRaw65)
    val ka = KeyAgreement.getInstance("ECDH")
    ka.init(priv)
    ka.doPhase(peerPub, true)
    val secret = ka.generateSecret()
    // Ensure 32 bytes
    return if (secret.size == 32) secret else toFixed32(BigInteger(1, secret))
  }

  fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
    val mac = Mac.getInstance("HmacSHA256")
    val actualSalt = if (salt.isEmpty()) ByteArray(32) else salt
    mac.init(SecretKeySpec(actualSalt, "HmacSHA256"))
    val prk = mac.doFinal(ikm)

    val out = ByteArray(length)
    var t = ByteArray(0)
    var pos = 0
    var counter = 1
    while (pos < length) {
      mac.init(SecretKeySpec(prk, "HmacSHA256"))
      mac.update(t)
      mac.update(info)
      mac.update(counter.toByte())
      t = mac.doFinal()
      val copy = minOf(t.size, length - pos)
      System.arraycopy(t, 0, out, pos, copy)
      pos += copy
      counter++
    }
    return out
  }

  private fun deriveKxResult(
    ecSecret: ByteArray,
    pqSecret: ByteArray,
    transcript: ByteArray,
    replyEncoded: String = "",
  ): KxResult {
    val ikm = AlienCodec.cat(ecSecret, pqSecret)
    val zeroSalt = ByteArray(32)
    val sharedSecret =
      hkdfSha256(
        ikm,
        zeroSalt,
        AlienCodec.cat("alien-key".toByteArray(StandardCharsets.UTF_8), transcript),
        32,
      )
    val chkFull =
      hkdfSha256(
        ikm,
        zeroSalt,
        AlienCodec.cat("alien-chk".toByteArray(StandardCharsets.UTF_8), transcript),
        32,
      )
    val chkCode =
      AlienCodec.hex(chkFull.copyOfRange(0, 6)).chunked(4).joinToString(" ").uppercase()
    return KxResult(
      sharedSecret = sharedSecret,
      checkCode = chkCode,
      isHybrid = pqSecret.isNotEmpty(),
      replyEncoded = replyEncoded,
    )
  }

  fun kxStart(hybrid: Boolean, alienScript: Boolean): KxOfferState {
    val (ecPriv, ecPubRaw) = generateEcP256()
    var kemSk: ByteArray? = null
    var kemPk = ByteArray(0)
    if (hybrid) {
      val kem = MlKem768.keygen()
      kemPk = kem.publicKey
      kemSk = kem.secretKey
    }
    val offerBytes =
      AlienCodec.cat(byteArrayOf(if (hybrid) 0xA2.toByte() else 0xA1.toByte()), ecPubRaw, kemPk)
    return KxOfferState(
      ecPrivateKey = ecPriv,
      mlKemSecretKey = kemSk,
      offerBytes = offerBytes,
      offerEncoded = AlienCodec.pack(offerBytes, alienScript),
    )
  }

  fun kxRespond(offerText: String, alienScript: Boolean): KxResult {
    val o = AlienCodec.unpack(offerText)
    if (o.isEmpty()) throw CryptoException(CryptoErrorKey.FORMAT, focusTarget = "kt")
    val tag = o[0].toInt() and 0xFF
    val hybrid = tag == 0xA2
    if (!(tag == 0xA1 || hybrid) || o.size != (if (hybrid) 1250 else 66)) {
      throw CryptoException(CryptoErrorKey.FORMAT, focusTarget = "kt")
    }
    val (ecPriv, ecPubRaw) = generateEcP256()
    val ecSecret = ecdhSecret(ecPriv, o.copyOfRange(1, 66))
    var pqSecret = ByteArray(0)
    var ct = ByteArray(0)
    if (hybrid) {
      try {
        val enc = MlKem768.encapsulate(o.copyOfRange(66, o.size))
        ct = enc.cipherText
        pqSecret = enc.sharedSecret
      } catch (_: Exception) {
        throw CryptoException(CryptoErrorKey.FORMAT, focusTarget = "kt")
      }
    }
    val replyBytes =
      AlienCodec.cat(byteArrayOf(if (hybrid) 0xB2.toByte() else 0xB1.toByte()), ecPubRaw, ct)
    val replyEncoded = AlienCodec.pack(replyBytes, alienScript)
    return deriveKxResult(ecSecret, pqSecret, AlienCodec.cat(o, replyBytes), replyEncoded)
  }

  fun kxFinish(replyText: String, offerState: KxOfferState?): KxResult {
    if (offerState == null) {
      throw CryptoException(CryptoErrorKey.MAKE_OFFER_FIRST)
    }
    val r = AlienCodec.unpack(replyText)
    if (r.isEmpty()) throw CryptoException(CryptoErrorKey.FORMAT, focusTarget = "kr")
    val tag = r[0].toInt() and 0xFF
    val hybrid = tag == 0xB2
    val offerWasHybrid = (offerState.offerBytes[0].toInt() and 0xFF) == 0xA2
    if (!(tag == 0xB1 || hybrid) || hybrid != offerWasHybrid || r.size != (if (hybrid) 1154 else 66)) {
      throw CryptoException(CryptoErrorKey.FORMAT, focusTarget = "kr")
    }
    val ecSecret = ecdhSecret(offerState.ecPrivateKey, r.copyOfRange(1, 66))
    var pqSecret = ByteArray(0)
    if (hybrid) {
      val sk = offerState.mlKemSecretKey ?: throw CryptoException(CryptoErrorKey.FORMAT, focusTarget = "kr")
      pqSecret =
        try {
          MlKem768.decapsulate(r.copyOfRange(66, r.size), sk)
        } catch (_: Exception) {
          throw CryptoException(CryptoErrorKey.FORMAT, focusTarget = "kr")
        }
    }
    return deriveKxResult(ecSecret, pqSecret, AlienCodec.cat(offerState.offerBytes, r))
  }
}
