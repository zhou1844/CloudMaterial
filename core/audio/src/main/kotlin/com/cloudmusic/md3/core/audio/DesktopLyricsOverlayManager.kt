package com.cloudmusic.md3.core.audio

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.cloudmusic.md3.core.datastore.UserPreferencesRepository
import com.cloudmusic.md3.core.logger.CloudLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Pure MD3 胶囊风格悬浮窗桌面歌词管理器：
 * - 跟随应用动态主题色与全局粗体排版
 * - 支持自由拖动、点击展开极简控制栏（上/播停/下/锁定/关闭）与锁定后触摸穿透
 */
@Singleton
class DesktopLyricsOverlayManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playerController: PlayerController,
    private val prefsRepo: UserPreferencesRepository
) {
    private val log = CloudLogger.tagged("core:audio:desktop-lyrics")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val windowManager: WindowManager by lazy {
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    private var rootView: LinearLayout? = null
    private var controlsRow: LinearLayout? = null
    private var playPauseBtn: TextView? = null
    private var primaryLineView: TextView? = null
    private var translatedLineView: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var hideControlsJob: Job? = null
    private var observeJob: Job? = null

    private var surfaceArgb: Int = 0xE61E1A22.toInt()
    private var accentArgb: Int = 0xFFE63946.toInt()
    private var isLocked: Boolean = false
    private var showTranslated: Boolean = true
    private var savedY: Int = -1

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    /** 同步应用动态取色主题，使桌面歌词胶囊与软件视觉统一 */
    fun updateThemeColors(deepSurfaceArgb: Int, accentColorArgb: Int) {
        surfaceArgb = (0xE2 shl 24) or (deepSurfaceArgb and 0x00FFFFFF)
        accentArgb = accentColorArgb
        applyCapsuleStyle()
    }

    fun startObserving() {
        if (observeJob != null) return
        observeJob = scope.launch {
            combine(
                prefsRepo.preferences,
                playerController.playerState,
                playerController.lyrics
            ) { prefs, playerState, lyrics ->
                Triple(prefs, playerState, lyrics)
            }.collect { (prefs, playerState, lyrics) ->
                showTranslated = prefs.showTranslatedLyrics
                val shouldShow = prefs.desktopLyricsEnabled && canDrawOverlays()
                if (!shouldShow) {
                    removeOverlay()
                    return@collect
                }
                if (rootView == null) {
                    createAndAttachOverlay(locked = prefs.desktopLyricsLocked)
                } else if (isLocked != prefs.desktopLyricsLocked) {
                    applyLockedState(prefs.desktopLyricsLocked)
                }

                // 渲染当前歌词句（无歌词时显示当前歌名与歌手）
                val activeLine = lyrics?.let { doc ->
                    val idx = doc.activeIndexAt(playerState.positionMs)
                    if (idx >= 0) doc.lines.getOrNull(idx) else doc.lines.firstOrNull()
                }
                val mainText = activeLine?.text?.takeIf { it.isNotBlank() }
                    ?: playerState.currentTrack?.let { "${it.name} - ${it.artistText}" }
                    ?: "CloudMaterial · 暂无播放歌曲"
                val transText = if (showTranslated) activeLine?.translatedText?.takeIf { it.isNotBlank() } else null

                primaryLineView?.let { tv ->
                    if (tv.text.toString() != mainText) tv.text = mainText
                }
                translatedLineView?.let { tv ->
                    if (transText != null) {
                        if (tv.text.toString() != transText) tv.text = transText
                        if (tv.visibility != View.VISIBLE) tv.visibility = View.VISIBLE
                    } else if (tv.visibility != View.GONE) {
                        tv.visibility = View.GONE
                    }
                }
                playPauseBtn?.text = if (playerState.isPlaying) "❚❚" else "▶"
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createAndAttachOverlay(locked: Boolean) {
        if (rootView != null || !canDrawOverlays()) return
        val dm = context.resources.displayMetrics
        val horizontalMargin = dp(24)
        val capsuleWidth = (dm.widthPixels - horizontalMargin * 2).coerceAtLeast(dp(240))

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(10), dp(18), dp(10))
        }

        // 极简 MD3 胶囊控制条（默认隐藏，点击歌词展开，3.5 秒自动收起）
        val controls = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(0, 0, 0, dp(6))
        }
        val prevBtn = makeControlPill("⏮") {
            playerController.skipPrevious()
            scheduleAutoHideControls()
        }
        val playBtn = makeControlPill("▶") {
            playerController.togglePlayPause()
            scheduleAutoHideControls()
        }
        val nextBtn = makeControlPill("⏭") {
            playerController.skipNext()
            scheduleAutoHideControls()
        }
        val lockBtn = makeControlPill("🔒") {
            scope.launch { prefsRepo.setDesktopLyricsLocked(true) }
        }
        val closeBtn = makeControlPill("✕") {
            scope.launch {
                prefsRepo.setDesktopLyricsLocked(false)
                prefsRepo.setDesktopLyricsEnabled(false)
            }
        }
        listOf(prevBtn, playBtn, nextBtn, lockBtn, closeBtn).forEach { btn ->
            controls.addView(btn, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            })
        }

        val mainTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setShadowLayer(4f, 0f, 1.5f, 0xCC000000.toInt())
        }

        val transTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xC8FFFFFF.toInt())
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
            setPadding(0, dp(2), 0, 0)
            setShadowLayer(3f, 0f, 1f, 0xBB000000.toInt())
        }

        container.addView(controls)
        container.addView(mainTv)
        container.addView(transTv)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val defaultY = if (savedY >= 0) savedY else dp(68)
        val params = WindowManager.LayoutParams(
            capsuleWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            computeFlags(locked),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = defaultY
        }

        // 支持自由拖动与轻点展开/收起控制条
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragged = false

        container.setOnTouchListener { _, event ->
            if (isLocked) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) > dp(4) || abs(dy) > dp(4)) {
                        dragged = true
                        params.x = startX + dx
                        params.y = (startY + dy).coerceIn(0, dm.heightPixels - dp(80))
                        savedY = params.y
                        runCatching { windowManager.updateViewLayout(container, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragged) {
                        toggleControlsVisibility()
                    }
                    true
                }
                else -> false
            }
        }

        rootView = container
        controlsRow = controls
        playPauseBtn = playBtn
        primaryLineView = mainTv
        translatedLineView = transTv
        layoutParams = params
        isLocked = locked
        applyCapsuleStyle()

        runCatching {
            windowManager.addView(container, params)
            log.i("Desktop lyrics overlay attached (locked=$locked)")
        }.onFailure { err ->
            log.e("Failed attaching desktop lyrics overlay", err)
            rootView = null
            layoutParams = null
        }
    }

    private fun makeControlPill(symbol: String, onClick: () -> Unit): TextView {
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(999).toFloat()
            setColor(0x2EFFFFFF)
        }
        return TextView(context).apply {
            text = symbol
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = bg
            setPadding(dp(11), dp(4), dp(11), dp(4))
            setOnClickListener { onClick() }
        }
    }

    private fun toggleControlsVisibility() {
        val row = controlsRow ?: return
        if (row.visibility == View.VISIBLE) {
            hideControlsJob?.cancel()
            row.visibility = View.GONE
        } else {
            row.visibility = View.VISIBLE
            scheduleAutoHideControls()
        }
    }

    private fun scheduleAutoHideControls() {
        hideControlsJob?.cancel()
        hideControlsJob = scope.launch {
            delay(3_500L)
            controlsRow?.visibility = View.GONE
        }
    }

    private fun applyLockedState(locked: Boolean) {
        isLocked = locked
        if (locked) {
            hideControlsJob?.cancel()
            controlsRow?.visibility = View.GONE
        }
        applyCapsuleStyle()
        val view = rootView ?: return
        val params = layoutParams ?: return
        params.flags = computeFlags(locked)
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun applyCapsuleStyle() {
        val view = rootView ?: return
        if (isLocked) {
            // 锁定态：更通透无边框浮层，不遮挡底层画面且完全触摸穿透
            val bg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(0x6616141A)
            }
            view.background = bg
        } else {
            // 解锁态：Pure MD3 胶囊卡片，同步动态主题色描边
            val strokeColor = (0x88 shl 24) or (accentArgb and 0x00FFFFFF)
            val bg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(28).toFloat()
                setColor(surfaceArgb)
                setStroke(dp(1), strokeColor)
            }
            view.background = bg
        }
    }

    private fun computeFlags(locked: Boolean): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (locked) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        return flags
    }

    private fun removeOverlay() {
        hideControlsJob?.cancel()
        val view = rootView ?: return
        runCatching { windowManager.removeView(view) }
        rootView = null
        controlsRow = null
        playPauseBtn = null
        primaryLineView = null
        translatedLineView = null
        layoutParams = null
        log.i("Desktop lyrics overlay removed")
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), context.resources.displayMetrics).toInt()
}
