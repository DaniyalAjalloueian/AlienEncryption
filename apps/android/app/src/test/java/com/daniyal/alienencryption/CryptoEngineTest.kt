package com.daniyal.alienencryption

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.daniyal.alienencryption.crypto.AlienCodec
import com.daniyal.alienencryption.crypto.AlienCrypto
import com.daniyal.alienencryption.crypto.CryptoException
import com.daniyal.alienencryption.crypto.EncryptionMode
import com.daniyal.alienencryption.crypto.Keccak
import com.daniyal.alienencryption.crypto.MediaVaultEngine
import com.daniyal.alienencryption.crypto.MediaVaultIndex
import com.daniyal.alienencryption.crypto.MlKem768
import com.daniyal.alienencryption.crypto.PasswordVaultEntry
import com.daniyal.alienencryption.crypto.VaultCrypto
import com.daniyal.alienencryption.crypto.VaultEntryKind
import com.daniyal.alienencryption.data.AlienPreferences
import com.daniyal.alienencryption.utils.QrUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CryptoEngineTest {

  @Test
  fun alienAlphabetHas256UniqueGlyphsAndRoundTrips() {
    assertEquals(256, AlienCodec.G.size)
    assertEquals(256, AlienCodec.R.size)
    assertEquals(8, AlienCodec.SEP.size)

    val sample = ByteArray(128) { it.toByte() }
    val encoded = AlienCodec.gEnc(sample)
    assertTrue(AlienCodec.isG(encoded))
    assertArrayEquals(sample, AlienCodec.gDec(encoded))
  }

  @Test
  fun keccakSha3_256MatchesNistVector() {
    val emptyDigest = AlienCodec.hex(Keccak.sha3_256(ByteArray(0)))
    assertEquals(
      "a7ffc6f8bf1ed76651c14756a061d662f580ff4de43b49fa82d80a4b80f8434a",
      emptyDigest,
    )
  }

  @Test
  fun mlKem768RoundTripAndImplicitRejection() {
    val kp = MlKem768.keygen()
    assertEquals(MlKem768.PUBLIC_KEY_BYTES, kp.publicKey.size)
    assertEquals(MlKem768.SECRET_KEY_BYTES, kp.secretKey.size)

    val enc = MlKem768.encapsulate(kp.publicKey)
    assertEquals(MlKem768.CIPHERTEXT_BYTES, enc.cipherText.size)
    assertEquals(MlKem768.SHARED_SECRET_BYTES, enc.sharedSecret.size)

    val dec = MlKem768.decapsulate(enc.cipherText, kp.secretKey)
    assertArrayEquals(enc.sharedSecret, dec)

    val tampered = enc.cipherText.copyOf().also { it[0] = (it[0].toInt() xor 0xFF).toByte() }
    val decTampered = MlKem768.decapsulate(tampered, kp.secretKey)
    assertFalse(enc.sharedSecret.contentEquals(decTampered))
  }

  @Test
  fun aesHexAndPassphraseRoundTrip() {
    val hexKey = AlienCodec.hex(AlienCrypto.randomBytes(32))
    val msg = "Secret message 🛸 سلام"

    val alienCipher =
      AlienCrypto.encryptMessage(msg, EncryptionMode.AES, hexKey, null, alienScript = true).output
    assertTrue(AlienCodec.isG(alienCipher))
    assertEquals(msg, AlienCrypto.decryptMessage(alienCipher, EncryptionMode.AES, hexKey, null))

    val b64Cipher =
      AlienCrypto.encryptMessage(msg, EncryptionMode.AES, "strong-passphrase-123", null, alienScript = false).output
    assertFalse(AlienCodec.isG(b64Cipher))
    assertEquals(
      msg,
      AlienCrypto.decryptMessage(b64Cipher, EncryptionMode.AES, "strong-passphrase-123", null),
    )
  }

  @Test
  fun rsa2048KeyGenPemAndEncryptDecrypt() {
    val kp = AlienCrypto.generateRsa2048()
    val parsedPub = AlienCrypto.parsePublicKeyPem(kp.publicPem)!!
    val parsedPriv = AlienCrypto.parsePrivateKeyPem(kp.privatePem, "")!!
    assertEquals(AlienCrypto.fingerprint(parsedPub), AlienCrypto.fingerprint(parsedPriv.derivedPublicKey!!))

    val msg = "RSA payload test"
    val cipher =
      AlienCrypto.encryptMessage(msg, EncryptionMode.RSA, "", parsedPub, alienScript = true).output
    val plain =
      AlienCrypto.decryptMessage(cipher, EncryptionMode.RSA, "", parsedPriv.privateKey)
    assertEquals(msg, plain)
  }

  @Test
  fun hybridAndClassicKeyExchangeAgreeOnSecretAndCheckCode() {
    for (hybrid in listOf(false, true)) {
      val offer = AlienCrypto.kxStart(hybrid = hybrid, alienScript = true)
      val expectedLen = if (hybrid) 1250 else 66
      assertEquals(expectedLen, offer.offerBytes.size)

      val responder = AlienCrypto.kxRespond(offer.offerEncoded, alienScript = true)
      val initiator = AlienCrypto.kxFinish(responder.replyEncoded, offer)

      assertArrayEquals(responder.sharedSecret, initiator.sharedSecret)
      assertEquals(responder.checkCode, initiator.checkCode)
      assertEquals(hybrid, initiator.isHybrid)
      assertNotEquals("", initiator.checkCode)
    }
  }

  @Test
  fun qrGenerateAndDecodeRoundTrip() {
    val payload = "SGVsbG9BbGllbkVuY3J5cHRpb24="
    val bmp = QrUtils.generateQrBitmap(payload, sizePx = 320)
    assertEquals(payload, QrUtils.decodeFromBitmap(bmp))
  }

  @Test
  fun hybridKeyExchangeDenseQrRoundTripsThroughBitmapAndYuv() {
    val offer = AlienCrypto.kxStart(hybrid = true, alienScript = true)
    val b64Payload = AlienCodec.b64(AlienCodec.unpack(offer.offerEncoded))
    val bmp = QrUtils.generateQrBitmap(b64Payload)
    assertEquals(b64Payload, QrUtils.decodeFromBitmap(bmp))

    // Also test YUV luminance decoding as delivered by CameraX ImageAnalysis
    val w = bmp.width
    val h = bmp.height
    val pixels = IntArray(w * h)
    bmp.getPixels(pixels, 0, w, 0, 0, w, h)
    val yBytes = ByteArray(w * h) { i ->
      val p = pixels[i]
      val r = (p ushr 16) and 0xFF
      if (r > 128) 235.toByte() else 16.toByte()
    }
    assertEquals(b64Payload, QrUtils.decodeFromYuv(yBytes, w, h, 90))
  }

  @Test
  fun passwordVaultMultiEntryAndLegacyMigrationRoundTrip() {
    val entries =
      listOf(
        PasswordVaultEntry(id = "id1", label = "Work key", secret = "secret-alpha-123", note = "Server"),
        PasswordVaultEntry(id = "id2", label = "Personal", secret = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"),
      )
    val cipherB64 = VaultCrypto.encryptPasswordVault(entries, "vault-pass-88")
    assertFalse(VaultCrypto.isLegacyFormat(cipherB64))
    val unlocked = VaultCrypto.decryptPasswordVault(cipherB64, "vault-pass-88", "Master key")
    assertEquals(2, unlocked.size)
    assertEquals("Work key", unlocked[0].label)
    assertEquals("secret-alpha-123", unlocked[0].secret)
    assertEquals("Server", unlocked[0].note)
    assertEquals("Personal", unlocked[1].label)

    // Wrong password should fail
    try {
      VaultCrypto.decryptPasswordVault(cipherB64, "wrong-pass", "Master key")
      fail("Expected CryptoException for wrong password")
    } catch (_: CryptoException) {
    }

    // Legacy single-string vault migration (600k rounds)
    val salt = AlienCrypto.randomBytes(16)
    val legacySealed = AlienCrypto.sealText("old-single-secret", AlienCrypto.kdf("legacy-pw-1", salt), salt)
    val legacyB64 = AlienCodec.b64(legacySealed)
    assertTrue(VaultCrypto.isLegacyFormat(legacyB64))
    val migrated = VaultCrypto.decryptPasswordVault(legacyB64, "legacy-pw-1", "Master key")
    assertEquals(1, migrated.size)
    assertEquals("Master key", migrated[0].label)
    assertEquals("old-single-secret", migrated[0].secret)
  }

  @Test
  fun passwordVaultRsaKeyPairRoundTrip() {
    val kp = AlienCrypto.generateRsa2048()
    val entries =
      listOf(
        PasswordVaultEntry(id = "p1", label = "AES Key", secret = "pass-123"),
        PasswordVaultEntry(
          id = "r1",
          label = "Device RSA",
          secret = "",
          kind = VaultEntryKind.RSA_KEYPAIR,
          rsaPublicPem = kp.publicPem,
          rsaPrivatePem = kp.privatePem,
          note = "Main keypair",
        ),
      )
    val cipherB64 = VaultCrypto.encryptPasswordVault(entries, "vault-pass-rsa")
    val unlocked = VaultCrypto.decryptPasswordVault(cipherB64, "vault-pass-rsa", "Master key")
    assertEquals(2, unlocked.size)
    assertEquals(VaultEntryKind.PASSPHRASE, unlocked[0].kind)
    assertEquals(VaultEntryKind.RSA_KEYPAIR, unlocked[1].kind)
    assertEquals("Device RSA", unlocked[1].label)
    assertEquals(kp.publicPem, unlocked[1].rsaPublicPem)
    assertEquals(kp.privatePem, unlocked[1].rsaPrivatePem)
    assertEquals("Main keypair", unlocked[1].note)
  }

  @Test
  fun mediaVaultCreateEncryptUnlockDecryptAndWipe() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    MediaVaultEngine.wipeEntireVault(context)

    val sampleFile = File(context.cacheDir, "sample_photo.png")
    val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(0xFF336699.toInt())
    FileOutputStream(sampleFile).use { fos -> bmp.compress(Bitmap.CompressFormat.PNG, 100, fos) }
    bmp.recycle()
    val originalBytes = sampleFile.readBytes()

    val created = MediaVaultEngine.createVault(context, "media-pw-1234")
    assertTrue(MediaVaultEngine.exists(context))
    assertFalse(MediaVaultEngine.isLegacyIndexFormat(context))

    val entry = MediaVaultEngine.importMediaUri(context, Uri.fromFile(sampleFile), created.masterKey)
    MediaVaultEngine.saveIndex(context, MediaVaultIndex(created.masterKey, listOf(entry)), "media-pw-1234")

    // Wrong password rejected
    try {
      MediaVaultEngine.unlockVault(context, "wrong-pw-0000")
      fail("Expected CryptoException for wrong vault password")
    } catch (_: CryptoException) {
    }

    val unlocked = MediaVaultEngine.unlockVault(context, "media-pw-1234")
    assertEquals(1, unlocked.entries.size)
    assertEquals("sample_photo.png", unlocked.entries[0].displayName)

    val outFile = File(context.cacheDir, "decrypted_photo.png")
    MediaVaultEngine.decryptMediaToFile(context, unlocked.entries[0], unlocked.masterKey, outFile)
    assertArrayEquals(originalBytes, outFile.readBytes())

    // Verify legacy 600k media vault index still unlocks cleanly
    val legacySalt = AlienCrypto.randomBytes(16)
    val legacyKey = AlienCrypto.kdf("media-pw-1234", legacySalt)
    val legacyJson = """{"v":1,"masterKey":"${AlienCodec.b64(created.masterKey)}","entries":[]}"""
    val legacyIdxBytes = AlienCrypto.sealText(legacyJson, legacyKey, legacySalt)
    File(context.filesDir, "media_vault/vault_index.enc").writeBytes(legacyIdxBytes)
    assertTrue(MediaVaultEngine.isLegacyIndexFormat(context))
    val unlockedLegacy = MediaVaultEngine.unlockVault(context, "media-pw-1234")
    assertArrayEquals(created.masterKey, unlockedLegacy.masterKey)

    MediaVaultEngine.deleteMediaFiles(context, unlocked.entries[0].id)
    MediaVaultEngine.wipeEntireVault(context)
    assertFalse(MediaVaultEngine.exists(context))
    sampleFile.delete()
    outFile.delete()
  }

  @Test
  fun biometricPreferencesDefaultToDisabledAndClearOnVaultWipe() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = AlienPreferences(context)
    val initial = prefs.flow.first()
    assertFalse(initial.appLockBioEnabled)
    assertFalse(initial.pwVaultBioEnabled)
    assertNull(initial.pwVaultBioBlob)
    assertFalse(initial.mediaVaultBioEnabled)
    assertNull(initial.mediaVaultBioBlob)

    prefs.setAppLockBio(true)
    prefs.setPwVaultBio(true, "c2VhbGVk")
    prefs.setMediaVaultBio(true, "bWVkaWE=")
    val updated = prefs.flow.first()
    assertTrue(updated.appLockBioEnabled)
    assertTrue(updated.pwVaultBioEnabled)
    assertEquals("c2VhbGVk", updated.pwVaultBioBlob)
    assertTrue(updated.mediaVaultBioEnabled)
    assertEquals("bWVkaWE=", updated.mediaVaultBioBlob)

    prefs.clearVault()
    val afterClear = prefs.flow.first()
    assertFalse(afterClear.pwVaultBioEnabled)
    assertNull(afterClear.pwVaultBioBlob)

    // Restore clean defaults
    prefs.setAppLockBio(false)
    prefs.setMediaVaultBio(false, null)
  }
}
