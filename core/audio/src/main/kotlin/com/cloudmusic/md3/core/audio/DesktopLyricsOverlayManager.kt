package com.cloudmusic.md3.core.audio

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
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
import kotlin.math.roundToInt

/** 与软件 MaterialTheme.colorScheme 完全同步的 MD3 悬浮窗调色板 */
data class Md3OverlayPalette(
    val surfaceContainerHigh: Int = 0xFF28242B.toInt(),
    val surfaceContainerHighest: Int = 0xFF332E37.toInt(),
    val primaryContainer: Int = 0xFF5D3F4B.toInt(),
    val onPrimaryContainer: Int = 0xFFFFD8E4.toInt(),
    val onSurface: Int = 0xFFECE6F0.toInt(),
    val onSurfaceVariant: Int = 0xFFCAC4D0.toInt(),
    val outlineVariant: Int = 0xFF49454F.toInt()
)

/**
 * Pure Material Design 3 悬浮窗桌面歌词管理器：
 * - 完整同步软件 MD3 ColorScheme（深/浅色 + 动态取色 + 自选主题色）
 * - 顶部 MD3 Drag Handle + Material Rounded 矢量图标 Tonal Action Bar + PrimaryContainer 播放主钮
 * - 实时调节不透明度（0% ~ 100%，0% 为无背景纯文字模式）
 * - 锁定后主歌词窗 100% 触摸穿透，同时在屏幕边缘挂载独立迷你 MD3 解锁圆钮，无需回应用即可随时一键解锁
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
    private var dragHandleView: View? = null
    private var controlsRow: LinearLayout? = null
    private var opacityRow: LinearLayout? = null
    private var opacitySeekBar: SeekBar? = null
    private var opacityPercentView: TextView? = null
    private var playPauseIconView: ImageView? = null
    private var opacityBtnView: ImageView? = null
    private var tonalButtons: MutableList<ImageView> = mutableListOf()
    private var primaryLineView: TextView? = null
    private var translatedLineView: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    // 锁定态独立悬浮解锁圆钮（贴边显示，点击立即解锁，无需返回应用）
    private var unlockFabView: ImageView? = null
    private var unlockFabParams: WindowManager.LayoutParams? = null

    private var hideControlsJob: Job? = null
    private var observeJob: Job? = null
    private var releaseDragJob: Job? = null

    private var palette: Md3OverlayPalette = Md3OverlayPalette()
    private var opacity: Float = 0.90f
    @Volatile
    private var isDraggingOpacity: Boolean = false
    private var isLocked: Boolean = false
    private var isPlayingNow: Boolean = false
    private var showTranslated: Boolean = true
    private var savedY: Int = -1

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    /** 同步应用完整 MD3 ColorScheme，确保深浅主题与动态取色 100% 一致 */
    fun updateMd3Palette(newPalette: Md3OverlayPalette) {
        if (palette == newPalette) return
        palette = newPalette
        applyMd3VisualStyle()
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
                    removeAllOverlays()
                    return@collect
                }

                val opacityChanged = !isDraggingOpacity && abs(opacity - prefs.desktopLyricsOpacity) > 0.005f
                if (!isDraggingOpacity) {
                    opacity = prefs.desktopLyricsOpacity.coerceIn(0f, 1f)
                }

                if (rootView == null) {
                    createAndAttachMainOverlay(locked = prefs.desktopLyricsLocked)
                } else {
                    if (isLocked != prefs.desktopLyricsLocked) {
                        applyLockedState(prefs.desktopLyricsLocked)
                    } else if (opacityChanged) {
                        applyMd3VisualStyle()
                    }
                }

                // 仅在非拖动状态同步滑块进度，彻底避免播放进度刷新导致滑块回跳
                if (!isDraggingOpacity) {
                    val targetProgress = (opacity * 100f).roundToInt()
                    opacitySeekBar?.let { sb ->
                        if (sb.progress != targetProgress) {
                            sb.progress = targetProgress
                        }
                    }
                    opacityPercentView?.text = "$targetProgress%"
                }

                // 渲染当前歌词句
                val activeLine = lyrics?.let { doc ->
                    val idx = doc.activeIndexAt(playerState.positionMs)
                    if (idx >= 0) doc.lines.getOrNull(idx) else doc.lines.firstOrNull()
                }
                val mainText = activeLine?.text?.takeIf { it.isNotBlank() }
                    ?: playerState.currentTrack?.let { "${it.name} · ${it.artistText}" }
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

                if (isPlayingNow != playerState.isPlaying) {
                    isPlayingNow = playerState.isPlaying
                    playPauseIconView?.setImageResource(
                        if (isPlayingNow) R.drawable.ic_md3_pause else R.drawable.ic_md3_play
                    )
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createAndAttachMainOverlay(locked: Boolean) {
        if (rootView != null || !canDrawOverlays()) return
        val dm = context.resources.displayMetrics
        val horizontalMargin = dp(20)
        val capsuleWidth = (dm.widthPixels - horizontalMargin * 2).coerceAtLeast(dp(260))

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(8), dp(18), dp(12))
            clipToOutline = true
        }

        // 1. 顶部 MD3 Drag Handle（32dp × 4dp 胶囊）
        val handle = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(4)).apply {
                bottomMargin = dp(6)
            }
            visibility = if (locked) View.GONE else View.VISIBLE
        }

        // 2. 主歌词与翻译歌词（允许自动换行完整展示长句，避免单行截断）
        val mainTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            isSingleLine = false
            maxLines = 4
            ellipsize = TextUtils.TruncateAt.END
            setLineSpacing(dp(2).toFloat(), 1.06f)
            letterSpacing = 0.01f
        }

        val transTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            isSingleLine = false
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            setLineSpacing(dp(1).toFloat(), 1.05f)
            visibility = View.GONE
            setPadding(0, dp(3), 0, 0)
        }

        // 3. Pure MD3 Tonal Action Bar（点击展开，5 秒自动收起）
        tonalButtons.clear()
        val controls = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(0, dp(10), 0, 0)
        }

        val prevBtn = makeMd3IconButton(R.drawable.ic_md3_skip_prev, isPrimary = false) {
            playerController.skipPrevious()
            scheduleAutoHideControls()
        }
        val playBtn = makeMd3IconButton(
            if (isPlayingNow) R.drawable.ic_md3_pause else R.drawable.ic_md3_play,
            isPrimary = true
        ) {
            playerController.togglePlayPause()
            scheduleAutoHideControls()
        }
        val nextBtn = makeMd3IconButton(R.drawable.ic_md3_skip_next, isPrimary = false) {
            playerController.skipNext()
            scheduleAutoHideControls()
        }
        val opBtn = makeMd3IconButton(R.drawable.ic_md3_opacity, isPrimary = false) {
            opacityRow?.let { row ->
                row.visibility = if (row.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
            scheduleAutoHideControls()
        }
        val lockBtn = makeMd3IconButton(R.drawable.ic_md3_lock, isPrimary = false) {
            scope.launch { prefsRepo.setDesktopLyricsLocked(true) }
        }
        val closeBtn = makeMd3IconButton(R.drawable.ic_md3_close, isPrimary = false) {
            scope.launch {
                prefsRepo.setDesktopLyricsLocked(false)
                prefsRepo.setDesktopLyricsEnabled(false)
            }
        }

        tonalButtons.addAll(listOf(prevBtn, nextBtn, opBtn, lockBtn, closeBtn))
        listOf(prevBtn, playBtn, nextBtn, opBtn, lockBtn, closeBtn).forEach { btn ->
            val w = if (btn === playBtn) dp(48) else dp(36)
            val h = dp(36)
            controls.addView(btn, LinearLayout.LayoutParams(w, h).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            })
        }

        // 4. 悬浮窗内置不透明度实时滑块行（0% ~ 100%）
        val opRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(4), dp(8), dp(4), 0)
        }
        val opLabel = TextView(context).apply {
            text = "透明度"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
        }
        val seekBar = SeekBar(context).apply {
            max = 100
            progress = (opacity * 100f).roundToInt()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            // 禁止外层窗口拖动监听抢占 SeekBar 水平滑动事件
            setOnTouchListener { v, event ->
                v.parent?.requestDisallowInterceptTouchEvent(true)
                if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_MOVE) {
                    isDraggingOpacity = true
                    releaseDragJob?.cancel()
                    hideControlsJob?.cancel()
                }
                false
            }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        isDraggingOpacity = true
                        opacity = (progress / 100f).coerceIn(0f, 1f)
                        opacityPercentView?.text = "$progress%"
                        applyMd3VisualStyle()
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {
                    isDraggingOpacity = true
                    releaseDragJob?.cancel()
                    hideControlsJob?.cancel()
                }
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    val finalVal = opacity
                    scope.launch { prefsRepo.setDesktopLyricsOpacity(finalVal) }
                    releaseDragJob?.cancel()
                    releaseDragJob = scope.launch {
                        delay(450L)
                        isDraggingOpacity = false
                    }
                    scheduleAutoHideControls()
                }
            })
        }
        val opPercent = TextView(context).apply {
            text = "${(opacity * 100f).roundToInt()}%"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.END
            minWidth = dp(38)
        }
        opRow.addView(opLabel)
        opRow.addView(seekBar, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(8)
            marginEnd = dp(6)
        })
        opRow.addView(opPercent)

        container.addView(handle)
        container.addView(mainTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        container.addView(transTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        container.addView(controls)
        container.addView(opRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val overlayType = overlayWindowType()
        val defaultY = if (savedY >= 0) savedY else dp(68)
        val params = WindowManager.LayoutParams(
            capsuleWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            computeMainFlags(locked),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = defaultY
        }

        // 自由拖动与轻点展开/收起 MD3 控制条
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
                    if (!dragged) toggleControlsVisibility()
                    true
                }
                else -> false
            }
        }

        rootView = container
        dragHandleView = handle
        controlsRow = controls
        opacityRow = opRow
        opacitySeekBar = seekBar
        opacityPercentView = opPercent
        playPauseIconView = playBtn
        opacityBtnView = opBtn
        primaryLineView = mainTv
        translatedLineView = transTv
        layoutParams = params
        isLocked = locked
        applyMd3VisualStyle()

        runCatching {
            windowManager.addView(container, params)
            if (locked) attachUnlockFab()
            log.i("MD3 desktop lyrics overlay attached (locked=$locked, opacity=$opacity)")
        }.onFailure { err ->
            log.e("Failed attaching desktop lyrics overlay", err)
            rootView = null
            layoutParams = null
        }
    }

    /** 锁定态独立悬浮解锁小圆钮：贴右边缘、半透明不遮挡，点击立即解锁，也可上下拖动避让 */
    @SuppressLint("ClickableViewAccessibility")
    private fun attachUnlockFab() {
        if (unlockFabView != null || !canDrawOverlays()) return
        val dm = context.resources.displayMetrics
        val fab = ImageView(context).apply {
            setImageResource(R.drawable.ic_md3_lock_open)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(7), dp(7), dp(7), dp(7))
            elevation = dp(4).toFloat()
            alpha = 0.72f
        }
        val fabSize = dp(32)
        val params = WindowManager.LayoutParams(
            fabSize,
            fabSize,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(6)
            y = (if (savedY >= 0) savedY else dp(68)) + dp(6)
        }

        var downY = 0f
        var startY = 0
        var dragged = false
        fab.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    startY = params.y
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (event.rawY - downY).toInt()
                    if (abs(dy) > dp(4)) {
                        dragged = true
                        params.y = (startY + dy).coerceIn(dp(24), dm.heightPixels - dp(80))
                        runCatching { windowManager.updateViewLayout(fab, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragged) {
                        scope.launch { prefsRepo.setDesktopLyricsLocked(false) }
                    }
                    true
                }
                else -> false
            }
        }

        unlockFabView = fab
        unlockFabParams = params
        applyUnlockFabStyle()
        runCatching { windowManager.addView(fab, params) }
    }

    private fun detachUnlockFab() {
        val fab = unlockFabView ?: return
        runCatching { windowManager.removeView(fab) }
        unlockFabView = null
        unlockFabParams = null
    }

    private fun makeMd3IconButton(iconRes: Int, isPrimary: Boolean, onClick: () -> Unit): ImageView {
        return ImageView(context).apply {
            setImageResource(iconRes)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = if (isPrimary) dp(7) else dp(8)
            setPadding(pad, pad, pad, pad)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
    }

    private fun toggleControlsVisibility() {
        val row = controlsRow ?: return
        if (row.visibility == View.VISIBLE) {
            hideControlsJob?.cancel()
            row.visibility = View.GONE
            opacityRow?.visibility = View.GONE
        } else {
            row.visibility = View.VISIBLE
            scheduleAutoHideControls()
        }
    }

    private fun scheduleAutoHideControls() {
        hideControlsJob?.cancel()
        hideControlsJob = scope.launch {
            delay(5_000L)
            controlsRow?.visibility = View.GONE
            opacityRow?.visibility = View.GONE
        }
    }

    private fun applyLockedState(locked: Boolean) {
        isLocked = locked
        if (locked) {
            hideControlsJob?.cancel()
            controlsRow?.visibility = View.GONE
            opacityRow?.visibility = View.GONE
            dragHandleView?.visibility = View.GONE
            attachUnlockFab()
        } else {
            dragHandleView?.visibility = View.VISIBLE
            detachUnlockFab()
        }
        applyMd3VisualStyle()
        val view = rootView ?: return
        val params = layoutParams ?: return
        params.flags = computeMainFlags(locked)
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun applyMd3VisualStyle() {
        val view = rootView ?: return
        val effectiveOpacity = if (isLocked) (opacity * 0.72f) else opacity
        val bgAlpha = (effectiveOpacity * 255f).roundToInt().coerceIn(0, 255)
        val cardFill = withAlpha(palette.surfaceContainerHigh, bgAlpha)
        val strokeAlpha = (effectiveOpacity * 160f).roundToInt().coerceIn(0, 160)
        val cardStroke = withAlpha(palette.outlineVariant, strokeAlpha)

        val cardBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(28).toFloat()
            setColor(cardFill)
            if (bgAlpha >= 24) {
                setStroke(dp(1), cardStroke)
            }
        }
        view.background = cardBg
        view.elevation = if (bgAlpha >= 24) dp(8).toFloat() else 0f

        // 顶部 MD3 Drag Handle
        dragHandleView?.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(999).toFloat()
            setColor(withAlpha(palette.onSurfaceVariant, 105))
        }

        // 文字颜色（纯透明背景时增强文字阴影确保清晰可读）
        val isPureTextMode = bgAlpha < 36
        primaryLineView?.apply {
            setTextColor(if (isPureTextMode) 0xFFFFFFFF.toInt() else palette.onSurface)
            setShadowLayer(
                if (isPureTextMode) 6f else 2f,
                0f,
                if (isPureTextMode) 2f else 1f,
                if (isPureTextMode) 0xDD000000.toInt() else 0x55000000
            )
        }
        translatedLineView?.apply {
            setTextColor(if (isPureTextMode) 0xE0FFFFFF.toInt() else palette.onSurfaceVariant)
            setShadowLayer(
                if (isPureTextMode) 5f else 1.5f,
                0f,
                if (isPureTextMode) 1.5f else 0.5f,
                if (isPureTextMode) 0xCC000000.toInt() else 0x44000000
            )
        }

        // MD3 PrimaryContainer 播放主按钮（胶囊圆角 + 水波纹）
        playPauseIconView?.apply {
            imageTintList = ColorStateList.valueOf(palette.onPrimaryContainer)
            background = makeRipplePill(palette.primaryContainer, palette.onPrimaryContainer)
        }

        // MD3 SurfaceContainerHighest 圆形 Tonal 次按钮
        tonalButtons.forEach { btn ->
            btn.imageTintList = ColorStateList.valueOf(palette.onSurface)
            btn.background = makeRipplePill(palette.surfaceContainerHighest, palette.onSurface)
        }

        // 不透明度滑块 MD3 配色
        opacityRow?.let { row ->
            (row.getChildAt(0) as? TextView)?.setTextColor(palette.onSurfaceVariant)
        }
        opacityPercentView?.setTextColor(palette.onPrimaryContainer)
        opacitySeekBar?.apply {
            progressTintList = ColorStateList.valueOf(palette.primaryContainer)
            thumbTintList = ColorStateList.valueOf(palette.onPrimaryContainer)
            progressBackgroundTintList = ColorStateList.valueOf(palette.outlineVariant)
        }

        applyUnlockFabStyle()
    }

    private fun applyUnlockFabStyle() {
        unlockFabView?.apply {
            imageTintList = ColorStateList.valueOf(palette.onPrimaryContainer)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(withAlpha(palette.primaryContainer, 215))
                setStroke(dp(1), withAlpha(palette.outlineVariant, 140))
            }
        }
    }

    private fun makeRipplePill(fillColor: Int, rippleBaseColor: Int): RippleDrawable {
        val content = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(999).toFloat()
            setColor(fillColor)
        }
        val rippleColor = ColorStateList.valueOf(withAlpha(rippleBaseColor, 48))
        return RippleDrawable(rippleColor, content, null)
    }

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun computeMainFlags(locked: Boolean): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (locked) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        return flags
    }

    private fun removeAllOverlays() {
        hideControlsJob?.cancel()
        detachUnlockFab()
        val view = rootView ?: return
        runCatching { windowManager.removeView(view) }
        rootView = null
        dragHandleView = null
        controlsRow = null
        opacityRow = null
        opacitySeekBar = null
        opacityPercentView = null
        playPauseIconView = null
        opacityBtnView = null
        tonalButtons.clear()
        primaryLineView = null
        translatedLineView = null
        layoutParams = null
        log.i("MD3 desktop lyrics overlay removed")
    }

    private fun withAlpha(argb: Int, alpha: Int): Int =
        ((alpha.coerceIn(0, 255)) shl 24) or (argb and 0x00FFFFFF)

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), context.resources.displayMetrics).toInt()
}
