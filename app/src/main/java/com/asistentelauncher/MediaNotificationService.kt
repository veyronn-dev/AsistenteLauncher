package com.asistentelauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class MediaNotificationService : NotificationListenerService() {
    private val manager by lazy { getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager }

    override fun onListenerConnected() { publish() }
    override fun onNotificationPosted(sbn: StatusBarNotification?) { publish() }
    override fun onNotificationRemoved(sbn: StatusBarNotification?) { publish() }

    private fun publish() {
        currentController = try {
            manager.getActiveSessions(ComponentName(this, MediaNotificationService::class.java))
                .firstOrNull { it.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING }
                ?: manager.getActiveSessions(ComponentName(this, MediaNotificationService::class.java)).firstOrNull()
        } catch (_: SecurityException) { null }
        sendBroadcast(Intent(ACTION_MEDIA_CHANGED).setPackage(packageName))
    }

    companion object {
        const val ACTION_MEDIA_CHANGED = "com.asistentelauncher.MEDIA_CHANGED"
        @Volatile var currentController: MediaController? = null
    }
}
