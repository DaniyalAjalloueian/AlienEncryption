package com.daniyal.alienencryption.utils

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.nio.charset.StandardCharsets
import java.security.InvalidKeyException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class BiometricAvailability {
  READY,
  NO_HARDWARE,
  NOT_ENROLLED,
  UNAVAILABLE,
}

sealed interface CipherPrepResult {
  data class Ready(val cipher: Cipher) : CipherPrepResult
  data object Invalidated : CipherPrepResult
  data object Failed : CipherPrepResult
}

object BiometricHelper {
  const val ALIAS_APP_LOCK = "alien_app_lock_bio_v1"
  const val ALIAS_PW_VAULT = "alien_pw_vault_bio_v1"
  const val ALIAS_MEDIA_VAULT = "alien_media_vault_bio_v1"

  private const val ANDROID_KEYSTORE = "AndroidKeyStore"
  private const val TRANSFORMATION = "AES/GCM/NoPadding"

  fun checkAvailability(context: Context): BiometricAvailability {
    val mgr = BiometricManager.from(context)
    return when (mgr.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)) {
      BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.READY
      BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NOT_ENROLLED
      BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
      BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE,
      -> BiometricAvailability.NO_HARDWARE
      else -> BiometricAvailability.UNAVAILABLE
    }
  }

  private fun generateKey(alias: String): SecretKey {
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    val builder =
      KeyGenParameterSpec.Builder(
        alias,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
      )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .setUserAuthenticationRequired(true)
        .setInvalidatedByBiometricEnrollment(true)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
    } else {
      @Suppress("DEPRECATION")
      builder.setUserAuthenticationValidityDurationSeconds(-1)
    }

    generator.init(builder.build())
    return generator.generateKey()
  }

  private fun getOrCreateKey(alias: String): SecretKey {
    val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val existing = ks.getKey(alias, null) as? SecretKey
    return existing ?: generateKey(alias)
  }

  private fun getExistingKey(alias: String): SecretKey? {
    val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    return ks.getKey(alias, null) as? SecretKey
  }

  fun deleteKey(alias: String) {
    try {
      val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
      if (ks.containsAlias(alias)) {
        ks.deleteEntry(alias)
      }
    } catch (_: Exception) {
    }
  }

  fun prepareEncryptCipher(alias: String): CipherPrepResult {
    return try {
      val cipher = Cipher.getInstance(TRANSFORMATION)
      try {
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(alias))
        CipherPrepResult.Ready(cipher)
      } catch (_: KeyPermanentlyInvalidatedException) {
        deleteKey(alias)
        cipher.init(Cipher.ENCRYPT_MODE, generateKey(alias))
        CipherPrepResult.Ready(cipher)
      } catch (_: InvalidKeyException) {
        deleteKey(alias)
        cipher.init(Cipher.ENCRYPT_MODE, generateKey(alias))
        CipherPrepResult.Ready(cipher)
      }
    } catch (_: Exception) {
      CipherPrepResult.Failed
    }
  }

  fun prepareDecryptCipher(alias: String, blobB64: String): CipherPrepResult {
    return try {
      val raw = Base64.decode(blobB64, Base64.NO_WRAP)
      if (raw.size <= 12) return CipherPrepResult.Invalidated
      val iv = raw.copyOfRange(0, 12)
      val key = getExistingKey(alias) ?: return CipherPrepResult.Invalidated
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
      CipherPrepResult.Ready(cipher)
    } catch (_: KeyPermanentlyInvalidatedException) {
      deleteKey(alias)
      CipherPrepResult.Invalidated
    } catch (_: InvalidKeyException) {
      deleteKey(alias)
      CipherPrepResult.Invalidated
    } catch (_: Exception) {
      CipherPrepResult.Failed
    }
  }

  fun sealSecret(authedCipher: Cipher, secret: String): String {
    val iv = authedCipher.iv
    val ct = authedCipher.doFinal(secret.toByteArray(StandardCharsets.UTF_8))
    val combined = ByteArray(iv.size + ct.size)
    System.arraycopy(iv, 0, combined, 0, iv.size)
    System.arraycopy(ct, 0, combined, iv.size, ct.size)
    return Base64.encodeToString(combined, Base64.NO_WRAP)
  }

  fun unsealSecret(authedCipher: Cipher, blobB64: String): String {
    val raw = Base64.decode(blobB64, Base64.NO_WRAP)
    val ct = raw.copyOfRange(12, raw.size)
    val plain = authedCipher.doFinal(ct)
    return String(plain, StandardCharsets.UTF_8)
  }

  fun verifyTokenWithCipher(authedCipher: Cipher): Boolean {
    return try {
      authedCipher.doFinal("alien_ok".toByteArray(StandardCharsets.UTF_8))
      true
    } catch (_: Exception) {
      false
    }
  }

  fun authenticateWithCipher(
    activity: FragmentActivity,
    title: String,
    subtitle: String,
    negativeText: String,
    cipher: Cipher,
    onSuccess: (Cipher) -> Unit,
    onError: (Int, String) -> Unit,
  ) {
    val executor = ContextCompat.getMainExecutor(activity)
    val prompt =
      BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
          override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            val resCipher = result.cryptoObject?.cipher ?: cipher
            onSuccess(resCipher)
          }

          override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            onError(errorCode, errString.toString())
          }

          override fun onAuthenticationFailed() {
            // System UI shows retry prompt automatically; keep listening
          }
        },
      )

    val info =
      BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setNegativeButtonText(negativeText)
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        .build()

    prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
  }
}

tailrec fun Context.findFragmentActivity(): FragmentActivity? =
  when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
  }
