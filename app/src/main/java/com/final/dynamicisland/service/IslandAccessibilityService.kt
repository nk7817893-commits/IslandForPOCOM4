package com.final.dynamicisland.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.final.dynamicisland.R
import com.final.dynamicisland.data.IslandPrefs
import com.final.dynamicisland.model.IslandContent
import com.final.dynamicisland.model.IslandMode
import com.final.dynamicisland.ui.MainActivity
import kotlin.math.abs

class IslandAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var prefs: IslandPrefs

    private var windowManager: WindowManager? = null
    private var rootView: View? = null
    private var islandPill: LinearLayout? = null
    private var ivIcon: ImageView? = null
    private var tvTitle: TextView? = null
    private var tvSubtitle: TextView? = null
    private var tvBadge: TextView? = null
    private var ivStatus: ImageView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var testContent: IslandContent? = null
    private var activeCallContent: IslandContent? = null
    private var notificationContent: IslandContent? = null
    private var musicContent: IslandContent? = null
    private var currentMusicSignature: String? = null
    private var dismissedMusicSignature: String? = null
    private var currentlyDisplayed: IslandContent? = null

    private val dismissTestRunnable = Runnable {
        testContent = null
        renderCurrentState()
    }

    private val dismissNotificationRunnable = Runnable {
        notificationContent = null
        renderCurrentState()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        prefs = IslandPrefs(this)
        setupOverlay()
        IslandNotificationService.instance?.refreshMediaState()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Window content retrieval is disabled; overlay updates are driven by IslandNotificationService.
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onUnbind(intent: Intent?): Boolean {
        teardownOverlay()
        if (instance === this) {
            instance = null
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardownOverlay()
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    fun showTestPopup() {
        mainHandler.post {
            mainHandler.removeCallbacks(dismissTestRunnable)
            val launchIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            val pending = PendingIntent.getActivity(
                this,
                REQUEST_CODE_TEST,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            testContent = IslandContent(
                mode = IslandMode.TEST,
                title = getString(R.string.test_popup_title),
                subtitle = getString(R.string.test_popup_subtitle),
                packageName = packageName,
                iconBitmap = null,
                contentIntent = pending
            )
            renderCurrentState()
            mainHandler.postDelayed(dismissTestRunnable, TEST_POPUP_DURATION_MS)
        }
    }

    fun showNotification(content: IslandContent) {
        mainHandler.post {
            mainHandler.removeCallbacks(dismissNotificationRunnable)
            notificationContent = content
            renderCurrentState()
            if (!prefs.keepUntilSwiped) {
                val delayMs = prefs.durationSeconds * 1000L
                mainHandler.postDelayed(dismissNotificationRunnable, delayMs)
            }
        }
    }

    fun updateActiveCall(content: IslandContent?) {
        mainHandler.post {
            activeCallContent = content
            renderCurrentState()
        }
    }

    fun updateMediaState(content: IslandContent?, trackSignature: String?) {
        mainHandler.post {
            musicContent = content
            currentMusicSignature = trackSignature
            if (content == null || trackSignature == null) {
                dismissedMusicSignature = null
            } else if (dismissedMusicSignature != null && dismissedMusicSignature != trackSignature) {
                // New track started playing; allow pill to appear again
                dismissedMusicSignature = null
            }
            renderCurrentState()
        }
    }

    fun updateOverlayLayout() {
        mainHandler.post {
            val wm = windowManager ?: return@post
            val root = rootView ?: return@post
            val params = layoutParams ?: return@post
            val pill = islandPill ?: return@post

            params.x = prefs.offsetX
            params.y = prefs.offsetY

            val pillLp = pill.layoutParams
            pillLp.width = dpToPx(prefs.pillWidthDp)
            pillLp.height = dpToPx(prefs.pillHeightDp)
            pill.layoutParams = pillLp

            if (root.isAttachedToWindow) {
                try {
                    wm.updateViewLayout(root, params)
                } catch (_: Exception) {
                    // Ignore if window is detaching
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    private fun setupOverlay() {
        if (rootView != null) return

        windowManager = getSystemService(WINDOW_SERVICE) as? WindowManager
        val wm = windowManager ?: return

        val view = LayoutInflater.from(this).inflate(R.layout.layout_dynamic_island, null)
        val pill = view.findViewById<LinearLayout>(R.id.islandPill)

        rootView = view
        islandPill = pill
        ivIcon = view.findViewById(R.id.ivIslandIcon)
        tvTitle = view.findViewById(R.id.tvIslandTitle)
        tvSubtitle = view.findViewById(R.id.tvIslandSubtitle)
        tvBadge = view.findViewById(R.id.tvIslandBadge)
        ivStatus = view.findViewById(R.id.ivIslandStatus)

        pill.layoutParams = pill.layoutParams.apply {
            width = dpToPx(prefs.pillWidthDp)
            height = dpToPx(prefs.pillHeightDp)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = prefs.offsetX
            y = prefs.offsetY
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        layoutParams = params

        attachGestureHandler(pill)

        view.visibility = View.GONE
        try {
            wm.addView(view, params)
        } catch (_: Exception) {
            rootView = null
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachGestureHandler(pill: LinearLayout) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val swipeUpThreshold = dpToPx(32).toFloat()

        var downX = 0f
        var downY = 0f
        var moved = false

        pill.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    moved = false
                    v.animate().cancel()
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        moved = true
                    }
                    if (dy < 0f) {
                        v.translationY = dy * 0.65f
                        v.alpha = (1f + dy / (swipeUpThreshold * 2.2f)).coerceIn(0.35f, 1f)
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    val dy = event.rawY - downY
                    if (dy < -swipeUpThreshold) {
                        v.animate()
                            .translationY(-dpToPx(64).toFloat())
                            .alpha(0f)
                            .setDuration(150L)
                            .withEndAction {
                                v.translationY = 0f
                                v.alpha = 1f
                                handleSwipeUpDismiss()
                            }
                            .start()
                    } else if (!moved) {
                        v.translationY = 0f
                        v.alpha = 1f
                        handlePillTap()
                    } else {
                        v.animate()
                            .translationY(0f)
                            .alpha(1f)
                            .setDuration(140L)
                            .start()
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    v.animate().translationY(0f).alpha(1f).setDuration(120L).start()
                    true
                }

                else -> false
            }
        }
    }

    private fun handleSwipeUpDismiss() {
        val current = currentlyDisplayed ?: return
        when (current.mode) {
            IslandMode.TEST -> {
                mainHandler.removeCallbacks(dismissTestRunnable)
                testContent = null
            }
            IslandMode.NOTIFICATION -> {
                mainHandler.removeCallbacks(dismissNotificationRunnable)
                notificationContent = null
            }
            IslandMode.CALL -> {
                activeCallContent = null
            }
            IslandMode.MUSIC -> {
                dismissedMusicSignature = currentMusicSignature
            }
            IslandMode.NONE -> Unit
        }
        renderCurrentState()
    }

    private fun handlePillTap() {
        val current = currentlyDisplayed ?: return
        var launched = false

        current.contentIntent?.let { pending ->
            try {
                pending.send()
                launched = true
            } catch (_: Exception) {
                launched = false
            }
        }

        if (!launched) {
            try {
                val launch = packageManager.getLaunchIntentForPackage(current.packageName)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(launch)
                }
            } catch (_: Exception) {
                // App has no launchable activity
            }
        }

        if (current.mode == IslandMode.NOTIFICATION) {
            mainHandler.removeCallbacks(dismissNotificationRunnable)
            notificationContent = null
            renderCurrentState()
        } else if (current.mode == IslandMode.TEST) {
            mainHandler.removeCallbacks(dismissTestRunnable)
            testContent = null
            renderCurrentState()
        }
    }

    private fun resolveTargetContent(): IslandContent? {
        testContent?.let { return it }
        activeCallContent?.let { return it }
        notificationContent?.let { return it }
        val music = musicContent
        if (music != null && currentMusicSignature != dismissedMusicSignature) {
            return music
        }
        return null
    }

    private fun renderCurrentState() {
        val root = rootView ?: return
        val pill = islandPill ?: return
        val target = resolveTargetContent()

        if (target == null) {
            currentlyDisplayed = null
            if (root.visibility != View.GONE) {
                pill.animate().cancel()
                pill.translationY = 0f
                pill.alpha = 1f
                root.visibility = View.GONE
            }
            return
        }

        val wasHidden = root.visibility != View.VISIBLE
        currentlyDisplayed = target

        tvTitle?.text = target.title
        tvSubtitle?.text = target.subtitle
        tvSubtitle?.visibility = if (target.subtitle.isBlank()) View.GONE else View.VISIBLE

        val iconBitmap: Bitmap? = target.iconBitmap
        if (iconBitmap != null && !iconBitmap.isRecycled) {
            ivIcon?.setImageBitmap(iconBitmap)
        } else {
            ivIcon?.setImageResource(
                when (target.mode) {
                    IslandMode.MUSIC -> R.drawable.ic_music_note
                    IslandMode.CALL -> R.drawable.ic_call
                    IslandMode.TEST -> R.drawable.ic_dynamic_island
                    else -> R.drawable.ic_notifications
                }
            )
        }

        when (target.mode) {
            IslandMode.CALL -> {
                tvBadge?.visibility = View.VISIBLE
                tvBadge?.text = getString(R.string.call_badge)
                ivStatus?.visibility = View.VISIBLE
                ivStatus?.setImageResource(R.drawable.ic_call)
            }
            IslandMode.MUSIC -> {
                tvBadge?.visibility = View.VISIBLE
                tvBadge?.text = getString(R.string.music_badge)
                ivStatus?.visibility = View.VISIBLE
                ivStatus?.setImageResource(R.drawable.ic_music_note)
            }
            else -> {
                tvBadge?.visibility = View.GONE
                ivStatus?.visibility = View.GONE
            }
        }

        if (wasHidden) {
            root.visibility = View.VISIBLE
            pill.animate().cancel()
            pill.alpha = 0f
            pill.scaleX = 0.86f
            pill.scaleY = 0.86f
            pill.translationY = -dpToPx(8).toFloat()
            pill.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(190L)
                .start()
        }
    }

    private fun teardownOverlay() {
        mainHandler.removeCallbacksAndMessages(null)
        val root = rootView
        if (root != null) {
            try {
                if (root.isAttachedToWindow) {
                    windowManager?.removeViewImmediate(root)
                }
            } catch (_: Exception) {
                // Ignore cleanup failure
            }
        }
        rootView = null
        islandPill = null
        ivIcon = null
        tvTitle = null
        tvSubtitle = null
        tvBadge = null
        ivStatus = null
        layoutParams = null
        windowManager = null
        currentlyDisplayed = null
        testContent = null
        activeCallContent = null
        notificationContent = null
        musicContent = null
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }

    companion object {
        private const val TEST_POPUP_DURATION_MS = 6000L
        private const val REQUEST_CODE_TEST = 1001

        @Volatile
        var instance: IslandAccessibilityService? = null
    }
}
