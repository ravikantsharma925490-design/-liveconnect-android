package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.SavedLoginHint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.liveConnectPrefs: DataStore<Preferences> by preferencesDataStore(
    name = "liveconnect_preferences"
)

class SessionStore(private val context: Context) {
    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val BEARER_TOKEN = stringPreferencesKey("bearer_session_token")
        val SAVED_LOGIN_EMAIL = stringPreferencesKey("saved_login_email")
        val SAVED_LOGIN_NAME = stringPreferencesKey("saved_login_name")
        val SAVED_LOGIN_PROVIDER = stringPreferencesKey("saved_login_provider")
        val SAVED_LOGIN_USERNAME = stringPreferencesKey("saved_login_username")
    }

    val isDarkTheme: Flow<Boolean> = context.liveConnectPrefs.data.map { prefs ->
        prefs[Keys.DARK_THEME] ?: true
    }

    val languageCode: Flow<String> = context.liveConnectPrefs.data.map { prefs ->
        prefs[Keys.LANGUAGE_CODE] ?: "en"
    }

    val bearerToken: Flow<String?> = context.liveConnectPrefs.data.map { prefs ->
        prefs[Keys.BEARER_TOKEN]
    }

    val savedLoginHint: Flow<SavedLoginHint?> = context.liveConnectPrefs.data.map { prefs ->
        val email = prefs[Keys.SAVED_LOGIN_EMAIL]
        if (email.isNullOrBlank()) null
        else SavedLoginHint(
            email = email,
            displayName = prefs[Keys.SAVED_LOGIN_NAME] ?: email.substringBefore('@'),
            provider = prefs[Keys.SAVED_LOGIN_PROVIDER] ?: "google",
            username = prefs[Keys.SAVED_LOGIN_USERNAME]
        )
    }

    suspend fun setDarkTheme(dark: Boolean) {
        context.liveConnectPrefs.edit { it[Keys.DARK_THEME] = dark }
    }

    suspend fun setLanguageCode(code: String) {
        context.liveConnectPrefs.edit { it[Keys.LANGUAGE_CODE] = code }
    }

    suspend fun saveBearerToken(token: String?) {
        context.liveConnectPrefs.edit {
            if (token.isNullOrBlank()) it.remove(Keys.BEARER_TOKEN)
            else it[Keys.BEARER_TOKEN] = token
        }
    }

    suspend fun saveLoginHint(hint: SavedLoginHint?) {
        context.liveConnectPrefs.edit {
            if (hint == null) {
                it.remove(Keys.SAVED_LOGIN_EMAIL)
                it.remove(Keys.SAVED_LOGIN_NAME)
                it.remove(Keys.SAVED_LOGIN_PROVIDER)
                it.remove(Keys.SAVED_LOGIN_USERNAME)
            } else {
                it[Keys.SAVED_LOGIN_EMAIL] = hint.email
                it[Keys.SAVED_LOGIN_NAME] = hint.displayName
                it[Keys.SAVED_LOGIN_PROVIDER] = hint.provider
                if (hint.username.isNullOrBlank()) it.remove(Keys.SAVED_LOGIN_USERNAME)
                else it[Keys.SAVED_LOGIN_USERNAME] = hint.username
            }
        }
    }
}
