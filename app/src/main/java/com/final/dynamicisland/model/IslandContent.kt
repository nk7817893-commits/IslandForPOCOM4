package com.final.dynamicisland.model

import android.app.PendingIntent
import android.graphics.Bitmap

enum class IslandMode {
    NONE,
    TEST,
    NOTIFICATION,
    MUSIC,
    CALL
}

data class IslandContent(
    val mode: IslandMode,
    val title: String,
    val subtitle: String,
    val packageName: String,
    val iconBitmap: Bitmap? = null,
    val contentIntent: PendingIntent? = null,
    val key: String? = null
)
