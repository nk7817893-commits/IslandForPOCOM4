package com.final.dynamicisland.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.final.dynamicisland.R
import com.final.dynamicisland.data.IslandPrefs
import com.final.dynamicisland.model.IslandContent
import com.final.dynamicisland.model.IslandMode
import com.final.dynamicisland.ui.MainActivity

class IslandNotificationService : NotificationListenerService() {

    private lateinit var prefs: IslandPrefs
    private var mediaSessionManager: MediaSessionManager? = null
    private lateinit var listenerComponent: ComponentName

    private val registeredControllers = mutableMapOf<MediaController, MediaController.Callback>()
    private val activeCallKeys = linkedSetOf<String>()

    private var lastNotificationFingerprint: String? = null
    private var lastNotificationTimeMs: Long = 0L

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            attachMediaControllers(controllers.orEmpty())
            evaluateActiveMedia()
        }

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = IslandPrefs(this)
        listenerComponent = ComponentName(this, IslandNotificationService::class.java)
        ensureForeground()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        ensureForeground()
        registerMediaSessionListener()
        syncExistingCallNotifications()
    }

    override fun onListenerDisconnected() {
        unregisterMediaSessionListener()
        super.onListenerDisconnected()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        ensureForeground()
        try {
            requestRebind(listenerComponent)
        } catch (_: Exception) {
            // Safe fallback
        }
    }

    override fun onDestroy() {
        unregisterMediaSessionListener()
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        // NEVER call cancelNotification() so system notifications and app badges remain intact.
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        if (!prefs.isAppAllowed(pkg)) return

        val extras = notification.extras
        val template = extras?.getString(Notification.EXTRA_TEMPLATE)
        val isCall = notification.category == Notification.CATEGORY_CALL ||
            template == TEMPLATE_CALL_STYLE

        if (isCall) {
            activeCallKeys.add(sbn.key)
            val caller = extractText(extras, Notification.EXTRA_TITLE)
                ?: getAppLabel(pkg)
            val callStatus = extractText(extras, Notification.EXTRA_TEXT)
                ?: getString(R.string.call_badge)
            val icon = extractNotificationBitmap(pkg, notification)

            IslandAccessibilityService.instance?.updateActiveCall(
                IslandContent(
                    mode = IslandMode.CALL,
                    title = caller,
                    subtitle = callStatus,
                    packageName = pkg,
                    iconBitmap = icon,
                    contentIntent = notification.contentIntent,
                    key = sbn.key
                )
            )
            return
        }

        // Ignore persistent/ongoing background notifications and media transport notifications
        if (sbn.isOngoing ||
            (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (notification.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        ) {
            return
        }

        if (template == TEMPLATE_MEDIA_STYLE ||
            notification.category == Notification.CATEGORY_TRANSPORT
        ) {
            return
        }

        val title = extractText(extras, Notification.EXTRA_TITLE)
            ?: extractText(extras, Notification.EXTRA_CONVERSATION_TITLE)
            ?: getAppLabel(pkg)
        val body = extractText(extras, Notification.EXTRA_BIG_TEXT)
            ?: extractText(extras, Notification.EXTRA_TEXT)
            ?: notification.tickerText?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: ""

        if (title.isBlank() && body.isBlank()) return

        val now = System.currentTimeMillis()
        val fingerprint = "${sbn.key}|$title|$body"
        if (fingerprint == lastNotificationFingerprint && (now - lastNotificationTimeMs) < 1500L) {
            return
        }
        lastNotificationFingerprint = fingerprint
        lastNotificationTimeMs = now

        val icon = extractNotificationBitmap(pkg, notification)
        IslandAccessibilityService.instance?.showNotification(
            IslandContent(
                mode = IslandMode.NOTIFICATION,
                title = title,
                subtitle = body,
                packageName = pkg,
                iconBitmap = icon,
                contentIntent = notification.contentIntent,
                key = sbn.key
            )
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (activeCallKeys.remove(sbn.key) && activeCallKeys.isEmpty()) {
            IslandAccessibilityService.instance?.updateActiveCall(null)
        }
    }

    fun refreshMediaState() {
        evaluateActiveMedia()
    }

    private fun ensureForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.toast_notification_channel_name),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(channel)

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_dynamic_island)
            .setContentTitle(getString(R.string.notif_foreground_title))
            .setContentText(getString(R.string.notif_foreground_text))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(contentIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                FOREGROUND_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(FOREGROUND_ID, notification)
        }
    }

    private fun registerMediaSessionListener() {
        try {
            mediaSessionManager =
                getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            val msm = mediaSessionManager ?: return
            msm.removeOnActiveSessionsChangedListener(sessionsChangedListener)
            msm.addOnActiveSessionsChangedListener(sessionsChangedListener, listenerComponent)
            attachMediaControllers(msm.getActiveSessions(listenerComponent))
            evaluateActiveMedia()
        } catch (_: SecurityException) {
            // Notification access not yet granted
        } catch (_: Exception) {
            // Ignore transient binder error
        }
    }

    private fun unregisterMediaSessionListener() {
        try {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {
            // Ignore
        }
        clearRegisteredControllers()
    }

    private fun attachMediaControllers(controllers: List<MediaController>) {
        clearRegisteredControllers()
        for (controller in controllers) {
            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    evaluateActiveMedia()
                }

                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    evaluateActiveMedia()
                }

                override fun onSessionDestroyed() {
                    evaluateActiveMedia()
                }
            }
            try {
                controller.registerCallback(callback)
                registeredControllers[controller] = callback
            } catch (_: Exception) {
                // Ignore destroyed session
            }
        }
    }

    private fun clearRegisteredControllers() {
        for ((controller, callback) in registeredControllers) {
            try {
                controller.unregisterCallback(callback)
            } catch (_: Exception) {
                // Ignore
            }
        }
        registeredControllers.clear()
    }

    private fun evaluateActiveMedia() {
        val accessibility = IslandAccessibilityService.instance ?: return

        val controllers = try {
            mediaSessionManager?.getActiveSessions(listenerComponent)
                ?: registeredControllers.keys.toList()
        } catch (_: Exception) {
            registeredControllers.keys.toList()
        }

        val playingController = controllers.firstOrNull { controller ->
            val pkg = controller.packageName
            val state = controller.playbackState?.state
            pkg != packageName &&
                prefs.isAppAllowed(pkg) &&
                state == PlaybackState.STATE_PLAYING
        }

        if (playingController == null) {
            accessibility.updateMediaState(null, null)
            return
        }

        val pkg = playingController.packageName
        val metadata = playingController.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?.takeIf { it.isNotBlank() }
            ?: getAppLabel(pkg)
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?.takeIf { it.isNotBlank() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?.takeIf { it.isNotBlank() }
            ?: getAppLabel(pkg)

        val rawArt = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val iconBitmap = if (rawArt != null && !rawArt.isRecycled) {
            scaleDownBitmap(rawArt, MAX_ICON_PX)
        } else {
            getAppIconBitmap(pkg)
        }

        val signature = "$pkg|$title|$artist"
        accessibility.updateMediaState(
            content = IslandContent(
                mode = IslandMode.MUSIC,
                title = title,
                subtitle = artist,
                packageName = pkg,
                iconBitmap = iconBitmap,
                contentIntent = playingController.sessionActivity
            ),
            trackSignature = signature
        )
    }

    private fun syncExistingCallNotifications() {
        try {
            val active = activeNotifications ?: return
            for (sbn in active) {
                val notification = sbn.notification ?: continue
                val template = notification.extras?.getString(Notification.EXTRA_TEMPLATE)
                val isCall = notification.category == Notification.CATEGORY_CALL ||
                    template == TEMPLATE_CALL_STYLE
                if (isCall && sbn.packageName != packageName && prefs.isAppAllowed(sbn.packageName)) {
                    onNotificationPosted(sbn)
                }
            }
        } catch (_: Exception) {
            // Ignore if listener not bound yet
        }
    }

    private fun extractText(extras: android.os.Bundle?, key: String): String? {
        return extras?.getCharSequence(key)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun extractNotificationBitmap(pkg: String, notification: Notification): Bitmap? {
        val largeIcon: Icon? = notification.getLargeIcon()
        if (largeIcon != null) {
            try {
                val drawable = largeIcon.loadDrawable(this)
                if (drawable != null) {
                    return drawableToSmallBitmap(drawable)
                }
            } catch (_: Exception) {
                // Fallback to app icon
            }
        }
        return getAppIconBitmap(pkg)
    }

    private fun getAppLabel(pkg: String): String {
        return try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            pkg
        }
    }

    private fun getAppIconBitmap(pkg: String): Bitmap? {
        return try {
            val drawable = packageManager.getApplicationIcon(pkg)
            drawableToSmallBitmap(drawable)
        } catch (_: Exception) {
            null
        }
    }

    private fun drawableToSmallBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            return scaleDownBitmap(drawable.bitmap, MAX_ICON_PX)
        }
        val bitmap = Bitmap.createBitmap(MAX_ICON_PX, MAX_ICON_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    private fun scaleDownBitmap(source: Bitmap, maxSize: Int): Bitmap {
        if (source.width <= maxSize && source.height <= maxSize) {
            return source
        }
        return Bitmap.createScaledBitmap(source, maxSize, maxSize, true)
    }

    companion object {
        private const val CHANNEL_ID = "dynamic_island_fg_channel"
        private const val FOREGROUND_ID = 4201
        private const val MAX_ICON_PX = 72
        private const val TEMPLATE_CALL_STYLE = "android.app.Notification\$CallStyle"
        private const val TEMPLATE_MEDIA_STYLE = "android.app.Notification\$MediaStyle"

        @Volatile
        var instance: IslandNotificationService? = null
    }
}
