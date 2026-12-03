package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.jarvisDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "jarvis_preferences"
)

data class JarvisSettings(
    val voiceFeedbackEnabled: Boolean = true,
    val speechLocaleTag: String = "en-IN",
    val hapticFeedbackEnabled: Boolean = true,
    val autoReadNotifications: Boolean = true,
    val sleepModeEnabled: Boolean = false,
    val alwaysOnGuardianEnabled: Boolean = false,
    val alwaysListeningEnabled: Boolean = true,
    val remoteLockSource: String = "",
    val cachedLockedVersionCode: Int = -1,
    val cachedLockTitle: String = "",
    val cachedLockMessage: String = "",
    val cachedLockUpdateUrl: String = ""
)

class JarvisPreferences(private val context: Context) {

    private object Keys {
        val VOICE_FEEDBACK = booleanPreferencesKey("voice_feedback_enabled")
        val SPEECH_LOCALE = stringPreferencesKey("speech_locale_tag")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback_enabled")
        val AUTO_READ_NOTIFICATIONS = booleanPreferencesKey("auto_read_notifications")
        val SLEEP_MODE = booleanPreferencesKey("sleep_mode_enabled")
        val ALWAYS_ON_GUARDIAN = booleanPreferencesKey("always_on_guardian_enabled")
        val ALWAYS_LISTENING = booleanPreferencesKey("always_listening_enabled")
        val REMOTE_LOCK_SOURCE = stringPreferencesKey("remote_lock_source")
        val CACHED_LOCKED_VERSION_CODE = intPreferencesKey("cached_locked_version_code")
        val CACHED_LOCK_TITLE = stringPreferencesKey("cached_lock_title")
        val CACHED_LOCK_MESSAGE = stringPreferencesKey("cached_lock_message")
        val CACHED_LOCK_UPDATE_URL = stringPreferencesKey("cached_lock_update_url")
    }

    val settingsFlow: Flow<JarvisSettings> = context.jarvisDataStore.data.map { prefs ->
        JarvisSettings(
            voiceFeedbackEnabled = prefs[Keys.VOICE_FEEDBACK] ?: true,
            speechLocaleTag = prefs[Keys.SPEECH_LOCALE] ?: "en-IN",
            hapticFeedbackEnabled = prefs[Keys.HAPTIC_FEEDBACK] ?: true,
            autoReadNotifications = prefs[Keys.AUTO_READ_NOTIFICATIONS] ?: true,
            sleepModeEnabled = prefs[Keys.SLEEP_MODE] ?: false,
            alwaysOnGuardianEnabled = prefs[Keys.ALWAYS_ON_GUARDIAN] ?: false,
            alwaysListeningEnabled = prefs[Keys.ALWAYS_LISTENING] ?: true,
            remoteLockSource = prefs[Keys.REMOTE_LOCK_SOURCE] ?: "",
            cachedLockedVersionCode = prefs[Keys.CACHED_LOCKED_VERSION_CODE] ?: -1,
            cachedLockTitle = prefs[Keys.CACHED_LOCK_TITLE] ?: "",
            cachedLockMessage = prefs[Keys.CACHED_LOCK_MESSAGE] ?: "",
            cachedLockUpdateUrl = prefs[Keys.CACHED_LOCK_UPDATE_URL] ?: ""
        )
    }

    suspend fun setVoiceFeedbackEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.VOICE_FEEDBACK] = enabled }
    }

    suspend fun setSpeechLocaleTag(localeTag: String) {
        context.jarvisDataStore.edit { it[Keys.SPEECH_LOCALE] = localeTag }
    }

    suspend fun setHapticFeedbackEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.HAPTIC_FEEDBACK] = enabled }
    }

    suspend fun setAutoReadNotifications(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.AUTO_READ_NOTIFICATIONS] = enabled }
    }

    suspend fun setSleepModeEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.SLEEP_MODE] = enabled }
    }

    suspend fun setAlwaysOnGuardianEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.ALWAYS_ON_GUARDIAN] = enabled }
    }

    suspend fun setAlwaysListeningEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.ALWAYS_LISTENING] = enabled }
    }

    suspend fun setRemoteLockSource(source: String) {
        context.jarvisDataStore.edit { it[Keys.REMOTE_LOCK_SOURCE] = source.trim() }
    }

    suspend fun saveCachedLockState(
        lockedVersionCode: Int,
        title: String,
        message: String,
        updateUrl: String
    ) {
        context.jarvisDataStore.edit { prefs ->
            prefs[Keys.CACHED_LOCKED_VERSION_CODE] = lockedVersionCode
            prefs[Keys.CACHED_LOCK_TITLE] = title
            prefs[Keys.CACHED_LOCK_MESSAGE] = message
            prefs[Keys.CACHED_LOCK_UPDATE_URL] = updateUrl
        }
    }

    suspend fun clearCachedLockState() {
        context.jarvisDataStore.edit { prefs ->
            prefs[Keys.CACHED_LOCKED_VERSION_CODE] = -1
            prefs[Keys.CACHED_LOCK_TITLE] = ""
            prefs[Keys.CACHED_LOCK_MESSAGE] = ""
            prefs[Keys.CACHED_LOCK_UPDATE_URL] = ""
        }
    }
}
