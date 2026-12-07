package com.aihuiji.meeting.service

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.graphics.PixelFormat
import android.graphics.Rect
import android.view.MotionEvent
import android.widget.FrameLayout
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.aihuiji.meeting.LauncherActivity
import com.aihuiji.meeting.TakeawayActivity
import com.aihuiji.meeting.MainActivity
import com.aihuiji.meeting.R
import com.aihuiji.meeting.container
import com.aihuiji.meeting.core.model.BarBounds
import com.aihuiji.meeting.core.model.IconPos
import com.aihuiji.meeting.core.model.ScreenSizeClass
import com.aihuiji.meeting.meeting.MicStatus
import com.aihuiji.meeting.ui.meeting.BarActions
import com.aihuiji.meeting.ui.meeting.BarChrome
import com.aihuiji.meeting.ui.meeting.CaptionBarContent
import com.aihuiji.meeting.ui.meeting.CaptionControlContent
import com.aihuiji.meeting.ui.meeting.CaptionSizing
import com.aihuiji.meeting.ui.meeting.FullscreenCaptionContent
import com.aihuiji.meeting.ui.meeting.LocalOrbWindowDp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aihuiji.meeting.ui.meeting.EDGE_ALL
import com.aihuiji.meeting.ui.meeting.IdleActions
import com.aihuiji.meeting.ui.meeting.IdleBarContent
import com.aihuiji.meeting.ui.meeting.EDGE_B
import com.aihuiji.meeting.ui.meeting.EDGE_L
import com.aihuiji.meeting.ui.meeting.EDGE_R
import com.aihuiji.meeting.ui.meeting.EDGE_T
import com.aihuiji.meeting.ui.meeting.LiveDialogs
import com.aihuiji.meeting.ui.meeting.LiveOverlay
import com.aihuiji.meeting.ui.meeting.MicAlert
import com.aihuiji.meeting.ui.meeting.MinimizedIcon
import com.aihuiji.meeting.ui.meeting.MinimizedIconSize
import com.aihuiji.meeting.ui.meeting.RawPointer
import com.aihuiji.meeting.ui.meeting.rawDrag
import com.aihuiji.meeting.ui.meeting.rememberLiveUiModel
import com.aihuiji.meeting.ui.theme.AiHuijiTheme
import android.widget.Toast
import com.aihuiji.meeting.export.DownloadsSink
import com.aihuiji.meeting.export.ExportFormat
import com.aihuiji.meeting.export.MinutesSaver
import com.aihuiji.meeting.export.SaveLocationStore
import com.aihuiji.meeting.export.TreeSink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Independent floating windows, each with its own geometry, drag, resize, minimise state and saved place:
 *  - the start window (before a meeting): the start control, language / font, records and settings;
 *  - during a meeting (转写中 v5.3c): the opaque caption bar docked above the navigation bar, and the orb floating
 *    on the right whose radial menu (暂停 / 语言 / 标准字号 / 最小化 / 关闭) fans out to the left; minimising hides
 *    the caption bar and leaves only the orb.
 * They are separate [WindowManager] views, so moving, resizing or minimising one never touches the other.
 * Neither window takes focus, so every touch outside them reaches the app below.
 */
class CaptionBarService : LifecycleService(), SavedStateRegistryOwner {
    private val savedState = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private val controller get() = container.meetingController
    private val settingsStore get() = container.settings

    private var dialogView: OverlayRoot? = null
    private var dialog by mutableStateOf<LiveOverlay?>(null)
    private var micDismissed by mutableStateOf<MicStatus?>(null)

    private var screenW = 0
    private var screenH = 0
    private var density = 1f
    private var sizing = PanelLayout.resolveOverlay(1920, 1080, 1f, 160f, 160f)
    private var bottomInsetPx = 0
    private var started = false
    private var meetingSeen = false
    private val startMinimized = MutableStateFlow(false)

    private val startPanel by lazy {
        Panel(
            kind = PanelKind.START,
            savedBounds = { settingsStore.value.startDock },
            saveBounds = { b -> settingsStore.update { it.copy(startDock = b) } },
            savedIcon = { settingsStore.value.startDockIcon },
            saveIcon = { p -> settingsStore.update { it.copy(startDockIcon = p) } },
            minimized = startMinimized,
            content = { chrome -> StartRoot(chrome) },
        )
    }

    private val captionPanel by lazy {
        Panel(
            kind = PanelKind.CAPTION,
            savedBounds = { settingsStore.value.captionDock },
            saveBounds = { b -> settingsStore.update { it.copy(captionDock = b) } },
            savedIcon = { IconPos() },
            saveIcon = {},
            minimized = MutableStateFlow(false),
            content = { chrome -> CaptionRoot(chrome) },
        )
    }

    private val controlPanel by lazy {
        Panel(
            kind = PanelKind.CONTROL,
            savedBounds = { settingsStore.value.controlDock },
            saveBounds = { b -> settingsStore.update { it.copy(controlDock = b) } },
            savedIcon = { settingsStore.value.controlDockIcon },
            saveIcon = { p -> settingsStore.update { it.copy(controlDockIcon = p) } },
            minimized = controller.barMinimized,
            content = { chrome -> ControlRoot(chrome) },
        )
    }

    override fun onCreate() {
        savedState.performRestore(null)
        super.onCreate()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        startInForeground()
        if (!started) begin() else expandVisible()
        return START_NOT_STICKY
    }

    private fun startInForeground() {
        val notification = MeetingForegroundService.buildNotification(this, R.string.notif_window)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun expandVisible() {
        if (controller.live.value != null) controller.setBarMinimized(false) else startMinimized.value = false
    }

    // ---------------------------------------------------------------- windows

    private fun begin() {
        started = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            screenW = bounds.width()
            screenH = bounds.height()
            bottomInsetPx = wm.currentWindowMetrics.windowInsets
                .getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars() or WindowInsets.Type.tappableElement()).bottom
        } else {
            // Android 9-10: the full display minus the app-usable height is the bottom navigation bar.
            val real = android.util.DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(real)
            screenW = real.widthPixels
            screenH = real.heightPixels
            bottomInsetPx = (real.heightPixels - resources.displayMetrics.heightPixels).coerceAtLeast(0)
        }
        val metrics = resources.displayMetrics
        sizing = PanelLayout.resolveOverlay(screenW, screenH, metrics.density, metrics.xdpi, metrics.ydpi)
        density = sizing.overlayDensity

        lifecycleScope.launch {
            controller.live.map { it != null }.distinctUntilChanged().collect { active ->
                when (PanelLayout.visible(active)) {
                    PanelKind.CAPTION -> {
                        meetingSeen = true
                        startPanel.detach()
                        startMinimized.value = false
                        captionPanel.attach()
                        controlPanel.attach()
                    }
                    else -> {
                        controlPanel.detach()
                        captionPanel.detach()
                        if (meetingSeen) {
                            // The start window always comes back to its bottom default once a meeting has ended.
                            settingsStore.update { it.copy(startDock = BarBounds(), startDockIcon = IconPos()) }
                            meetingSeen = false
                        }
                        startPanel.attach()
                    }
                }
            }
        }
        lifecycleScope.launch {
            controller.barSuppressed.collect { hidden ->
                startPanel.refreshVisibility()
                captionPanel.refreshVisibility()
                controlPanel.refreshVisibility()
                dialogView?.visibility = if (hidden) View.GONE else View.VISIBLE
            }
        }
        lifecycleScope.launch {
            controller.barMinimized.collect { captionPanel.refreshVisibility() }
        }
        lifecycleScope.launch {
            controller.captionFullscreen.collect { full ->
                captionPanel.applyFullscreen(full)
                controlPanel.refreshVisibility()
            }
        }
        lifecycleScope.launch {
            // Discrete row presets are the reliable height path; re-apply when rows/font/translation change.
            // Skip while fullscreen so the reading layout is not shrunk back to a row preset.
            combine(
                settingsStore.settings.map { Triple(it.captionRows, it.captionSize, it.screenSize) },
                controller.live.map { it?.translationEnabled },
                controller.captionFullscreen,
            ) { triple, translationOn, full -> Triple(triple, translationOn, full) }
                .distinctUntilChanged()
                .collect { (_, _, full) -> if (!full) captionPanel.applyCaptionRowsHeight() }
        }
        lifecycleScope.launch {
            combine(controller.live, snapshotFlow { dialog }, snapshotFlow { micDismissed }) { live, d, dismissed ->
                val mic = live?.mic
                d != null || (mic != null && mic !is MicStatus.Ok && mic != dismissed)
            }.distinctUntilChanged().collect { setDialogVisible(it) }
        }
    }

    /** Start/caption use the 80% panel scale; the orb/radial keep the previous adaptive-pack scale. */
    private fun densityFor(kind: PanelKind): Float = when (kind) {
        PanelKind.CONTROL -> sizing.controlDensity
        else -> sizing.overlayDensity
    }

    private fun composeView(
        densityOverride: Float? = null,
        orbWindowDp: Float? = null,
        content: @Composable () -> Unit,
    ): OverlayRoot = OverlayRoot(this).apply {
        setViewTreeLifecycleOwner(this@CaptionBarService)
        setViewTreeSavedStateRegistryOwner(this@CaptionBarService)
        addView(
            ComposeView(context).apply {
                setContent {
                    val base = LocalDensity.current
                    val d = densityOverride ?: density
                    CompositionLocalProvider(
                        LocalDensity provides Density(d, base.fontScale),
                        LocalOrbWindowDp provides (orbWindowDp ?: sizing.orbWindowOverlayDp),
                    ) {
                        AiHuijiTheme { content() }
                    }
                }
            },
        )
    }

    private fun setDialogVisible(visible: Boolean) {
        if (visible && dialogView == null) {
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply { gravity = Gravity.TOP or Gravity.START }
            val view = composeView { DialogRoot() }
            wm.addView(view, lp)
            dialogView = view
        } else if (!visible) {
            dialogView?.let { runCatching { wm.removeView(it) } }
            dialogView = null
        }
    }

    /** One floating window: its view, geometry, drag / resize gestures and the bar-to-icon animation. */
    private inner class Panel(
        private val kind: PanelKind,
        private val savedBounds: () -> BarBounds,
        private val saveBounds: (BarBounds) -> Unit,
        private val savedIcon: () -> IconPos,
        private val saveIcon: (IconPos) -> Unit,
        private val minimized: StateFlow<Boolean>,
        private val content: @Composable (BarChrome) -> Unit,
    ) {
        private val layoutDensity: Float get() = densityFor(kind)

        private val spec = PanelLayout.spec(kind)
        private var view: OverlayRoot? = null
        private var params: WindowManager.LayoutParams? = null
        private var job: Job? = null
        /** Resting rectangle; for the control panel always the collapsed one, whatever its flyout does to the window. */
        private val barRect = Rect()
        private val iconRect = Rect()
        private var fitW = 0
        private var fitH = 0
        private var fitTop = 0
        /** Extra height grown above [barRect] while the start-bar language/font submenu is open. */
        private var menuExtraTop = 0
        private var iconPlaced = false
        private var isMini = false
        private var gestureStart = Rect()
        private var animator: ValueAnimator? = null

        val chrome = BarChrome(
            edges = if (kind == PanelKind.CONTROL) 0 else EDGE_ALL,
            move = { onTap ->
                Modifier.rawDrag(
                    onStart = ::beginGesture,
                    onDrag = ::dragMove,
                    onEnd = { moved -> if (moved) endGesture() else onTap?.invoke() },
                )
            },
            resize = { mask ->
                Modifier.rawDrag(
                    slopPx = 0f,
                    onStart = ::beginGesture,
                    onDrag = { dx, dy -> dragResize(mask, dx, dy) },
                    onEnd = { endGesture() },
                )
            },
        )

        fun attach() {
            if (view != null) return
            restoreRects()
            isMini = minimized.value
            val start = if (isMini) iconRect else barRect
            val lp = WindowManager.LayoutParams(
                start.width(),
                start.height(),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = start.left
                y = start.top
            }
            val v = composeView(
                content = { content(chrome) },
                densityOverride = densityFor(kind),
                orbWindowDp = if (kind == PanelKind.CONTROL) sizing.orbWindowOverlayDp else null,
            )
            if (shouldHide()) v.visibility = View.GONE
            wm.addView(v, lp)
            view = v
            params = lp
            job = lifecycleScope.launch { minimized.collect { applyMinimized(it) } }
        }

        fun detach() {
            job?.cancel()
            job = null
            animator?.cancel()
            view?.let { runCatching { wm.removeView(it) } }
            view = null
            params = null
        }

        private fun shouldHide(): Boolean {
            if (controller.barSuppressed.value) return true
            // Fullscreen reading fills the display — hide the orb so it does not sit on the text.
            if (kind == PanelKind.CONTROL && controller.captionFullscreen.value) return true
            if (kind == PanelKind.CAPTION && controller.barMinimized.value && !controller.captionFullscreen.value) return true
            return false
        }

        fun refreshVisibility() {
            view?.visibility = if (shouldHide()) View.GONE else View.VISIBLE
        }

        /** Expand caption overlay to the full display, or restore the floating dock geometry. */
        fun applyFullscreen(fullscreen: Boolean) {
            if (kind != PanelKind.CAPTION || screenW <= 0 || screenH <= 0) return
            if (view == null) return
            if (fullscreen) {
                // Persist the floating rect first so exit can restore drag/resize place.
                if (!isMini) {
                    val cur = currentRect()
                    if (cur.width() > 0 && cur.height() < screenH) {
                        barRect.set(cur)
                        saveBounds(BarBounds(cur.left, cur.top, cur.width(), cur.height()))
                    }
                }
                isMini = false
                applyRect(Rect(0, 0, screenW, screenH))
                refreshVisibility()
            } else {
                restoreRects()
                applyCaptionRowsHeight()
                if (!isMini) applyRect(barRect)
                refreshVisibility()
            }
        }

        /** The orb's content asks for room: grow around the fixed orb window, to its left and above / below (and back). */
        fun fit(widthPx: Int, heightPx: Int, topExtPx: Int) {
            if (kind != PanelKind.CONTROL) return
            fitW = widthPx
            fitH = heightPx
            fitTop = topExtPx
            if (view == null) return
            applyRect(fitRect())
        }

        /**
         * Start bar: grow the overlay upward so language / font submenus sit in free space above a
         * bottom dock (never clipped below the screen). Resting [barRect] stays unchanged.
         */
        fun expandForMenu(extraTopPx: Int) {
            if (kind != PanelKind.START) return
            val next = extraTopPx.coerceAtLeast(0)
            if (next == menuExtraTop) return
            menuExtraTop = next
            if (view == null || isMini) return
            applyRect(startDisplayRect())
        }

        private fun fitRect(): Rect {
            val c = barRect
            val h = max(fitH, c.height())
            val w = max(fitW, c.width())
            val top = c.top - fitTop
            return Rect(c.right - w, top, c.right, top + h)
        }

        private fun startDisplayRect(): Rect {
            if (menuExtraTop <= 0) return Rect(barRect)
            val top = (barRect.top - menuExtraTop).coerceAtLeast(0)
            return Rect(barRect.left, top, barRect.right, barRect.bottom)
        }

        fun setKeyboard(on: Boolean) {
            val v = view ?: return
            val p = params ?: return
            val flag = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            val next = if (on) p.flags and flag.inv() else p.flags or flag
            if (next == p.flags) return
            p.flags = next
            runCatching { wm.updateViewLayout(v, p) }
        }

        private fun restoreRects() {
            val r = if (kind == PanelKind.CONTROL) {
                PanelLayout.controlRect(savedBounds(), screenW, screenH, sizing.controlDensity, sizing.orbWindowOverlayDp)
            } else {
                PanelLayout.initialRect(
                    spec, savedBounds(), screenW, screenH, layoutDensity, bottomInsetPx,
                    panelWidthPx = if (kind == PanelKind.START || kind == PanelKind.CAPTION) sizing.panelWidthPx else null,
                    forcedHeightPx = if (kind == PanelKind.CAPTION) captionRowsHeightPx() else null,
                )
            }
            barRect.set(r.left, r.top, r.right, r.bottom)
            val size = (MinimizedIconSize.value * layoutDensity).toInt()
            val pos = savedIcon()
            iconPlaced = pos.isSet
            val ix = (if (pos.isSet) pos.x else barRect.right - size - (BAR_RING_DP * layoutDensity).toInt()).coerceIn(0, max(0, screenW - size))
            val iy = (if (pos.isSet) pos.y else barRect.bottom - size).coerceIn(0, max(0, screenH - size))
            if (kind == PanelKind.CONTROL) iconRect.set(barRect) else iconRect.set(ix, iy, ix + size, iy + size)
        }

        /** Height for the current captionRows / font / bilingual layout (CAPTION only). */
        private fun captionRowsHeightPx(): Int {
            val s = settingsStore.value
            val screenClass = if (s.screenSize == ScreenSizeClass.AUTO) {
                CaptionSizing.detect(this@CaptionBarService)
            } else {
                s.screenSize
            }
            val sizeSp = CaptionSizing.bar(screenClass, s.captionSize)
            val bilingual = controller.live.value?.translationEnabled ?: true
            return PanelLayout.captionBarHeightPx(
                rows = s.captionRows.lines,
                sizeSp = sizeSp,
                bilingual = bilingual,
                density = layoutDensity,
                screenH = screenH,
            )
        }

        /**
         * Apply the discrete row preset while keeping drag x/y (and width). Persists the new height
         * so free resize remains possible afterward but presets stay the primary path.
         */
        fun applyCaptionRowsHeight() {
            if (kind != PanelKind.CAPTION || screenH <= 0) return
            val hPx = captionRowsHeightPx()
            val c = if (view != null) currentRect() else barRect
            if (c.width() <= 0) return
            val top = c.top.coerceIn(0, max(0, screenH - hPx))
            val next = Rect(c.left, top, c.right, top + hPx)
            barRect.set(next)
            if (view != null && !isMini) applyRect(next)
            saveBounds(BarBounds(next.left, next.top, next.width(), next.height()))
        }

        private fun currentRect(): Rect {
            val p = params ?: return Rect(barRect)
            return Rect(p.x, p.y, p.x + p.width, p.y + p.height)
        }

        private fun applyRect(rect: Rect) {
            val v = view ?: return
            val p = params ?: return
            p.x = rect.left
            p.y = rect.top
            p.width = rect.width()
            p.height = rect.height()
            runCatching { wm.updateViewLayout(v, p) }
        }

        private fun applyMinimized(target: Boolean) {
            if (target == isMini || view == null) return
            isMini = target
            if (kind == PanelKind.CONTROL) {
                applyRect(fitRect())
                return
            }
            val hadMenuExpand = kind == PanelKind.START && menuExtraTop > 0
            if (kind == PanelKind.START) menuExtraTop = 0
            val from = currentRect()
            if (target) {
                // Do not persist the temporary upward expansion used for submenus.
                if (!hadMenuExpand) barRect.set(from)
                if (!iconPlaced) {
                    val size = iconRect.width()
                    val pad = (BAR_RING_DP * layoutDensity).toInt()
                    val x = (barRect.right - size - pad).coerceIn(0, max(0, screenW - size))
                    val y = (barRect.bottom - size).coerceIn(0, max(0, screenH - size))
                    iconRect.set(x, y, x + size, y + size)
                }
            }
            animateTo(from, if (target) iconRect else barRect)
        }

        private fun animateTo(from: Rect, to: Rect) {
            animator?.cancel()
            val end = Rect(to)
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 260
                interpolator = DecelerateInterpolator(1.6f)
                addUpdateListener {
                    val f = it.animatedValue as Float
                    fun lerp(a: Int, b: Int) = (a + (b - a) * f).roundToInt()
                    applyRect(Rect(lerp(from.left, end.left), lerp(from.top, end.top), lerp(from.right, end.right), lerp(from.bottom, end.bottom)))
                }
                start()
            }
        }

        private fun beginGesture() {
            animator?.cancel()
            gestureStart = currentRect()
        }

        private fun dragMove(dx: Float, dy: Float) {
            val s = gestureStart
            if (kind == PanelKind.CONTROL) {
                val cw = barRect.width()
                val ch = barRect.height()
                val extScale = (sizing.orbWindowOverlayDp / PanelLayout.ORB_WINDOW_DP).coerceAtLeast(1f)
                val minX = (PanelLayout.RADIAL_EXT_LEFT_DP * extScale * layoutDensity).toInt()
                val minY = (PanelLayout.RADIAL_EXT_TOP_DP * extScale * layoutDensity).toInt()
                val maxY = max(minY, screenH - ch - (PanelLayout.RADIAL_EXT_BOTTOM_DP * extScale * layoutDensity).toInt())
                val orbLeft = (s.right - cw + dx).roundToInt().coerceIn(min(minX, max(0, screenW - cw)), max(0, screenW - cw))
                val orbTop = (s.top + fitTop + dy).roundToInt().coerceIn(minY, maxY)
                val right = orbLeft + cw
                val top = orbTop - fitTop
                applyRect(Rect(right - s.width(), top, right, top + s.height()))
                return
            }
            val x = (s.left + dx).roundToInt().coerceIn(0, max(0, screenW - s.width()))
            val y = (s.top + dy).roundToInt().coerceIn(0, max(0, screenH - s.height()))
            applyRect(Rect(x, y, x + s.width(), y + s.height()))
        }

        private fun dragResize(mask: Int, dx: Float, dy: Float) {
            val s = gestureStart
            val minW = (spec.minWDp * layoutDensity).toInt()
            val minH = (spec.minHDp * layoutDensity).toInt()
            // Start/caption stay within ~80% intent (soft max); control orb keeps full freedom.
            val maxW = if (kind == PanelKind.CONTROL) screenW
            else (screenW * PanelLayout.PANEL_WIDTH_MAX_FRAC).toInt().coerceAtLeast(minW)
            val maxH = (screenH * spec.maxHFraction).toInt()
            var l = s.left
            var t = s.top
            var r = s.right
            var b = s.bottom
            if (mask and EDGE_L != 0) l = (s.left + dx).roundToInt().coerceIn(max(0, r - maxW), r - minW)
            if (mask and EDGE_R != 0) r = (s.right + dx).roundToInt().coerceIn(l + minW, min(screenW, l + maxW))
            if (mask and EDGE_T != 0) t = (s.top + dy).roundToInt().coerceIn(max(0, b - maxH), b - minH)
            if (mask and EDGE_B != 0) b = (s.bottom + dy).roundToInt().coerceIn(t + minH, min(screenH, t + maxH))
            applyRect(Rect(l, t, r, b))
        }

        private fun endGesture() {
            val rect = currentRect()
            if (kind == PanelKind.CONTROL) {
                val cw = barRect.width()
                val ch = barRect.height()
                barRect.set(rect.right - cw, rect.top + fitTop, rect.right, rect.top + fitTop + ch)
                saveBounds(BarBounds(barRect.left, barRect.top, cw, ch))
            } else if (isMini) {
                iconRect.set(rect)
                iconPlaced = true
                saveIcon(IconPos(rect.left, rect.top))
            } else if (kind == PanelKind.START && menuExtraTop > 0) {
                // Keep submenu expansion out of persisted startDock; re-apply display frame.
                val resting = Rect(rect.left, rect.top + menuExtraTop, rect.right, rect.bottom)
                barRect.set(resting)
                saveBounds(BarBounds(resting.left, resting.top, resting.width(), resting.height()))
                applyRect(startDisplayRect())
            } else {
                barRect.set(rect)
                saveBounds(BarBounds(rect.left, rect.top, rect.width(), rect.height()))
            }
        }
    }

    // ---------------------------------------------------------------- content

    private var savingMinutes = false

    /** 保存到本机 from the start window: writes PDF / Markdown / TXT straight to the last chosen folder (Download/AI会记 by default). */
    private fun saveMinutesLocally(id: String) {
        val record = container.repository.get(id) ?: return
        if (savingMinutes) return
        savingMinutes = true
        lifecycleScope.launch {
            val message = try {
                val result = withContext(Dispatchers.IO) {
                    val tree = SaveLocationStore(this@CaptionBarService).tree
                    val sink = tree?.let { runCatching { TreeSink(this@CaptionBarService, it) }.getOrNull() } ?: DownloadsSink(this@CaptionBarService)
                    MinutesSaver.save(ExportFormat.entries.map { container.exporter.export(record, it) to it }, sink)
                }
                if (result.ok) getString(R.string.post_saved, result.saved.size, result.where)
                else getString(R.string.post_save_failed, result.failed.joinToString())
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                getString(R.string.post_save_failed, e.message ?: e.javaClass.simpleName)
            } finally {
                savingMinutes = false
            }
            Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
        }
    }

    private val idleActions by lazy {
        IdleActions(
            start = { LauncherActivity.requestStart(this, settingsStore.value.remoteAudio) },
            openRecords = { MainActivity.open(this, MainActivity.ROUTE_HISTORY) },
            openSettings = { MainActivity.open(this, MainActivity.ROUTE_SETTINGS) },
            openProvision = { MainActivity.open(this, MainActivity.ROUTE_PROVISION) },
            openMinutes = { MainActivity.open(this, MainActivity.ROUTE_SUMMARY, it) },
            takeAway = { TakeawayActivity.openQr(this, it) },
            saveLocal = ::saveMinutesLocally,
            minimize = { startMinimized.value = true },
            close = { stopSelf() },
        )
    }

    private val actions by lazy {
        BarActions(
            minimize = { controller.setBarMinimized(true) },
            openEnd = { dialog = LiveOverlay.End },
            segmentMenu = { dialog = LiveOverlay.SegmentMenu(it) },
            wantKeyboard = { controlPanel.setKeyboard(it) },
            enterFullscreen = { controller.setCaptionFullscreen(true) },
            exitFullscreen = { controller.setCaptionFullscreen(false) },
        )
    }

    @Composable
    private fun StartRoot(chrome: BarChrome) {
        val mini by startMinimized.collectAsStateWithLifecycle()
        Crossfade(targetState = mini, animationSpec = tween(220), label = "start") { isMini ->
            if (isMini) MinimizedIcon(null, chrome, onExpand = { startMinimized.value = false })
            else IdleBarContent(idleActions, chrome, onMenuSpacePx = startPanel::expandForMenu)
        }
    }

    @Composable
    private fun CaptionRoot(chrome: BarChrome) {
        val model = rememberLiveUiModel() ?: return
        val fullscreen by controller.captionFullscreen.collectAsStateWithLifecycle()
        Crossfade(targetState = fullscreen, animationSpec = tween(220), label = "caption-mode") { full ->
            if (full) FullscreenCaptionContent(model, actions)
            else CaptionBarContent(model, actions, chrome)
        }
    }

    @Composable
    private fun ControlRoot(chrome: BarChrome) {
        val model = rememberLiveUiModel()
        val mini by controller.barMinimized.collectAsStateWithLifecycle()
        CaptionControlContent(
            model = model,
            actions = actions,
            chrome = chrome,
            minimized = mini,
            onRestore = { controller.setBarMinimized(false) },
            onFit = controlPanel::fit,
        )
    }

    @Composable
    private fun DialogRoot() {
        val model = rememberLiveUiModel() ?: return
        Box(Modifier.fillMaxSize()) {
            LiveDialogs(model, dialog, onOverlay = { dialog = it })
            val mic = model.live.mic
            MicAlert(model, dismissed = mic == micDismissed, onDismiss = { micDismissed = mic })
        }
    }

    override fun onDestroy() {
        dialogView?.let { runCatching { wm.removeView(it) } }
        dialogView = null
        startPanel.detach()
        captionPanel.detach()
        controlPanel.detach()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 1002
        private const val BAR_RING_DP = 24

        fun show(context: Context) {
            if (Settings.canDrawOverlays(context)) context.startForegroundService(Intent(context, CaptionBarService::class.java))
        }

        fun hide(context: Context) {
            context.stopService(Intent(context, CaptionBarService::class.java))
        }
    }
}

/** Overlay root: publishes raw touch coordinates for window drag/resize and drops palm-sized contacts. */
private class OverlayRoot(context: Context) : FrameLayout(context) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        RawPointer.update(ev)
        val palmPx = 40f * resources.displayMetrics.density
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && ev.touchMajor > palmPx * 3) return true
        return super.dispatchTouchEvent(ev)
    }
}
