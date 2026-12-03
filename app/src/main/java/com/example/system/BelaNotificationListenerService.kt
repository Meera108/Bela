package com.example.system

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

private const val TAG = "BelaNotifListener"

class BelaNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        BelaRuntimeState.setNotificationListenerOnline(true)
        Log.d(TAG, "Bela Notification Listener connected")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        BelaRuntimeState.setNotificationListenerOnline(false)
        Log.d(TAG, "Bela Notification Listener disconnected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val statusBarNotif = sbn ?: return
        if (statusBarNotif.packageName == packageName) return

        val notification = statusBarNotif.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val body = bigText.ifBlank { normalText }

        if (title.isBlank() && body.isBlank()) return

        val appName = try {
            val appInfo = packageManager.getApplicationInfo(statusBarNotif.packageName, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (e: Exception) {
            statusBarNotif.packageName.substringAfterLast('.')
        }

        BelaRuntimeState.pushNotification(
            CapturedNotification(
                key = statusBarNotif.key,
                appName = appName,
                packageName = statusBarNotif.packageName,
                title = title.ifBlank { appName },
                text = body,
                timestampMillis = statusBarNotif.postTime
            )
        )
    }

    companion object {
        fun isNotificationAccessEnabled(context: Context): Boolean {
            val enabledListeners = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ).orEmpty()
            val component = ComponentName(context, BelaNotificationListenerService::class.java)
            return enabledListeners.contains(component.flattenToString()) ||
                enabledListeners.contains(component.flattenToShortString())
        }
    }
}
