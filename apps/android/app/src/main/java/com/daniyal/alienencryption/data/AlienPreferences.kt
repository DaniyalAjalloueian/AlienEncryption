package com.daniyal.alienencryption.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.daniyal.alienencryption.crypto.EncryptionMode
import com.daniyal.alienencryption.i18n.AppLang
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale

private val Context.alienDataStore by preferencesDataStore(name = "alien_prefs")

data class StoredPreferences(
  val darkTheme: Boolean?,
  val lang: AppLang,
  val mode: EncryptionMode,
  val alienScript: Boolean,
  val autoClearIdle: Boolean,
  val compressFirst: Boolean,
  val autoSave: Boolean,
  val vaultCipher: String?,
  val legacyMasterKey: String?,
  val appLockBioEnabled: Boolean = false,
  val pwVaultBioEnabled: Boolean = false,
  val pwVaultBioBlob: String? = null,
  val mediaVaultBioEnabled: Boolean = false,
  val mediaVaultBioBlob: String? = null,
)

class AlienPreferences(private val context: Context) {
  private object Keys {
    val THEME = stringPreferencesKey("alien_theme")
    val LANG = stringPreferencesKey("alien_lang")
    val MODE = stringPreferencesKey("alien_mode")
    val ALIEN_SCRIPT = booleanPreferencesKey("alien_script")
    val IDLE_CLEAR = booleanPreferencesKey("alien_idle")
    val COMPRESS_FIRST = booleanPreferencesKey("alien_cz")
    val AUTO_SAVE = booleanPreferencesKey("alien_as")
    val VAULT = stringPreferencesKey("alien_vault")
    val MASTER_KEY = stringPreferencesKey("alien_master_key")
    val APP_LOCK_BIO = booleanPreferencesKey("alien_app_lock_bio")
    val PW_VAULT_BIO_ENABLED = booleanPreferencesKey("alien_pw_vault_bio_enabled")
    val PW_VAULT_BIO_BLOB = stringPreferencesKey("alien_pw_vault_bio_blob")
    val MEDIA_VAULT_BIO_ENABLED = booleanPreferencesKey("alien_media_vault_bio_enabled")
    val MEDIA_VAULT_BIO_BLOB = stringPreferencesKey("alien_media_vault_bio_blob")
  }

  private val defaultLang: AppLang =
    if (Locale.getDefault().language.lowercase() == "fa") AppLang.FA else AppLang.EN

  val flow: Flow<StoredPreferences> =
    context.alienDataStore.data.map { prefs ->
      val themeStr = prefs[Keys.THEME]
      val darkTheme =
        when (themeStr) {
          "dark" -> true
          "light" -> false
          else -> null
        }
      val lang =
        when (prefs[Keys.LANG]) {
          "fa" -> AppLang.FA
          "en" -> AppLang.EN
          else -> defaultLang
        }
      val mode =
        when (prefs[Keys.MODE]) {
          "rsa" -> EncryptionMode.RSA
          else -> EncryptionMode.AES
        }
      val pwBlob = prefs[Keys.PW_VAULT_BIO_BLOB]
      val mvBlob = prefs[Keys.MEDIA_VAULT_BIO_BLOB]
      StoredPreferences(
        darkTheme = darkTheme,
        lang = lang,
        mode = mode,
        alienScript = prefs[Keys.ALIEN_SCRIPT] ?: true,
        autoClearIdle = prefs[Keys.IDLE_CLEAR] ?: false,
        compressFirst = prefs[Keys.COMPRESS_FIRST] ?: false,
        autoSave = prefs[Keys.AUTO_SAVE] ?: false,
        vaultCipher = prefs[Keys.VAULT],
        legacyMasterKey = prefs[Keys.MASTER_KEY],
        appLockBioEnabled = prefs[Keys.APP_LOCK_BIO] ?: false,
        pwVaultBioEnabled = (prefs[Keys.PW_VAULT_BIO_ENABLED] ?: false) && !pwBlob.isNullOrEmpty(),
        pwVaultBioBlob = pwBlob,
        mediaVaultBioEnabled = (prefs[Keys.MEDIA_VAULT_BIO_ENABLED] ?: false) && !mvBlob.isNullOrEmpty(),
        mediaVaultBioBlob = mvBlob,
      )
    }

  suspend fun setDarkTheme(dark: Boolean) {
    context.alienDataStore.edit { it[Keys.THEME] = if (dark) "dark" else "light" }
  }

  suspend fun setLang(lang: AppLang) {
    context.alienDataStore.edit { it[Keys.LANG] = lang.code }
  }

  suspend fun setMode(mode: EncryptionMode) {
    if (mode != EncryptionMode.KX) {
      context.alienDataStore.edit { it[Keys.MODE] = mode.id }
    }
  }

  suspend fun setAlienScript(enabled: Boolean) {
    context.alienDataStore.edit { it[Keys.ALIEN_SCRIPT] = enabled }
  }

  suspend fun setAutoClearIdle(enabled: Boolean) {
    context.alienDataStore.edit { it[Keys.IDLE_CLEAR] = enabled }
  }

  suspend fun setCompressFirst(enabled: Boolean) {
    context.alienDataStore.edit { it[Keys.COMPRESS_FIRST] = enabled }
  }

  suspend fun setAutoSave(enabled: Boolean) {
    context.alienDataStore.edit { it[Keys.AUTO_SAVE] = enabled }
  }

  suspend fun saveVault(cipherB64: String) {
    context.alienDataStore.edit {
      it[Keys.VAULT] = cipherB64
      it.remove(Keys.MASTER_KEY)
    }
  }

  suspend fun clearVault() {
    context.alienDataStore.edit {
      it.remove(Keys.VAULT)
      it.remove(Keys.MASTER_KEY)
      it.remove(Keys.PW_VAULT_BIO_ENABLED)
      it.remove(Keys.PW_VAULT_BIO_BLOB)
    }
  }

  suspend fun setAppLockBio(enabled: Boolean) {
    context.alienDataStore.edit { it[Keys.APP_LOCK_BIO] = enabled }
  }

  suspend fun setPwVaultBio(enabled: Boolean, blobB64: String?) {
    context.alienDataStore.edit {
      it[Keys.PW_VAULT_BIO_ENABLED] = enabled && !blobB64.isNullOrEmpty()
      if (enabled && !blobB64.isNullOrEmpty()) {
        it[Keys.PW_VAULT_BIO_BLOB] = blobB64
      } else {
        it.remove(Keys.PW_VAULT_BIO_BLOB)
      }
    }
  }

  suspend fun setMediaVaultBio(enabled: Boolean, blobB64: String?) {
    context.alienDataStore.edit {
      it[Keys.MEDIA_VAULT_BIO_ENABLED] = enabled && !blobB64.isNullOrEmpty()
      if (enabled && !blobB64.isNullOrEmpty()) {
        it[Keys.MEDIA_VAULT_BIO_BLOB] = blobB64
      } else {
        it.remove(Keys.MEDIA_VAULT_BIO_BLOB)
      }
    }
  }
}
