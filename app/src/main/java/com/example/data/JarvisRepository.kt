package com.example.data

import kotlinx.coroutines.flow.Flow

class JarvisRepository(
    private val dao: CommandLogDao,
    private val preferences: JarvisPreferences
) {
    val recentLogs: Flow<List<CommandLogEntity>> = dao.observeRecentLogs()
    val settings: Flow<JarvisSettings> = preferences.settingsFlow

    suspend fun logCommand(entry: CommandLogEntity) {
        dao.insertLog(entry)
    }

    suspend fun deleteLog(id: Long) {
        dao.deleteLogById(id)
    }

    suspend fun clearLogs() {
        dao.clearAllLogs()
    }

    suspend fun setVoiceFeedbackEnabled(enabled: Boolean) {
        preferences.setVoiceFeedbackEnabled(enabled)
    }

    suspend fun setSpeechLocaleTag(localeTag: String) {
        preferences.setSpeechLocaleTag(localeTag)
    }

    suspend fun setHapticFeedbackEnabled(enabled: Boolean) {
        preferences.setHapticFeedbackEnabled(enabled)
    }

    suspend fun setAutoReadNotifications(enabled: Boolean) {
        preferences.setAutoReadNotifications(enabled)
    }

    suspend fun setSleepModeEnabled(enabled: Boolean) {
        preferences.setSleepModeEnabled(enabled)
    }

    suspend fun setAlwaysOnGuardianEnabled(enabled: Boolean) {
        preferences.setAlwaysOnGuardianEnabled(enabled)
    }

    suspend fun setAlwaysListeningEnabled(enabled: Boolean) {
        preferences.setAlwaysListeningEnabled(enabled)
    }

    suspend fun setRemoteLockSource(source: String) {
        preferences.setRemoteLockSource(source)
    }

    suspend fun saveCachedLockState(
        lockedVersionCode: Int,
        title: String,
        message: String,
        updateUrl: String
    ) {
        preferences.saveCachedLockState(lockedVersionCode, title, message, updateUrl)
    }

    suspend fun clearCachedLockState() {
        preferences.clearCachedLockState()
    }
}
