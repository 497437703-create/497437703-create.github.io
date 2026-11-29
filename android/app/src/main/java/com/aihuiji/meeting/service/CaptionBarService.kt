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
import com.aihuiji.meeting.meeting.MicStatus
import com.aihuiji.meeting.ui.meeting.BarActions
import com.aihuiji.meeting.ui.meeting.BarChrome
import com.aihuiji.meeting.ui.meeting.CaptionBarContent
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
 * Two independent floating windows, each with its own geometry, drag, resize, minimise state and saved place:
 *  - the start window (before a meeting): the start control, language / font, records and settings;
 *  - the caption window (during a meeting): live captions only, docked to the bottom.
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
            savedBounds = { settingsStore.value.captionBar },
            saveBounds = { b -> settingsStore.update { it.copy(captionBar = b) } },
            savedIcon = { settingsStore.value.captionIcon },
            saveIcon = { p -> settingsStore.update { it.copy(captionIcon = p) } },
            minimized = controller.barMinimized,
            content = { chrome -> CaptionRoot(chrome) },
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
        density = resources.displayMetrics.density
        val bounds = wm.currentWindowMetrics.bounds
        screenW = bounds.width()
        screenH = bounds.height()

        lifecycleScope.launch {
            controller.live.map { it != null }.distinctUntilChanged().collect { active ->
                when (PanelLayout.visible(active)) {
                    PanelKind.CAPTION -> {
                        meetingSeen = true
                        startPanel.detach()
                        startMinimized.value = false
                        captionPanel.attach()
                    }
                    PanelKind.START -> {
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
                val v = if (hidden) View.GONE else View.VISIBLE
                startPanel.setVisibility(v)
                captionPanel.setVisibility(v)
                dialogView?.visibility = v
            }
        }
        lifecycleScope.launch {
            combine(controller.live, snapshotFlow { dialog }, snapshotFlow { micDismissed }) { live, d, dismissed ->
                val mic = live?.mic
                d != null || (mic != null && mic !is MicStatus.Ok && mic != dismissed)
            }.distinctUntilChanged().collect { setDialogVisible(it) }
        }
    }

    private fun composeView(content: @Composable () -> Unit): OverlayRoot = OverlayRoot(this).apply {
        setViewTreeLifecycleOwner(this@CaptionBarService)
        setViewTreeSavedStateRegistryOwner(this@CaptionBarService)
        addView(ComposeView(context).apply { setContent { AiHuijiTheme { content() } } })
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
        private val spec = PanelLayout.spec(kind)
        private var view: OverlayRoot? = null
        private var params: WindowManager.LayoutParams? = null
        private var job: Job? = null
        private val barRect = Rect()
        private val iconRect = Rect()
        private var iconPlaced = false
        private var isMini = false
        private var gestureStart = Rect()
        private var animator: ValueAnimator? = null

        val chrome = BarChrome(
            edges = EDGE_ALL,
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
            val v = composeView { content(chrome) }
            if (controller.barSuppressed.value) v.visibility = View.GONE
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

        fun setVisibility(v: Int) {
            view?.visibility = v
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
            val r = PanelLayout.initialRect(spec, savedBounds(), screenW, screenH, density)
            barRect.set(r.left, r.top, r.right, r.bottom)
            val size = (MinimizedIconSize.value * density).toInt()
            val pos = savedIcon()
            iconPlaced = pos.isSet
            val ix = (if (pos.isSet) pos.x else barRect.right - size - (BAR_RING_DP * density).toInt()).coerceIn(0, max(0, screenW - size))
            val iy = (if (pos.isSet) pos.y else barRect.bottom - size).coerceIn(0, max(0, screenH - size))
            iconRect.set(ix, iy, ix + size, iy + size)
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
            val from = currentRect()
            if (target) {
                barRect.set(from)
                if (!iconPlaced) {
                    val size = iconRect.width()
                    val pad = (BAR_RING_DP * density).toInt()
                    val x = (from.right - size - pad).coerceIn(0, max(0, screenW - size))
                    val y = (from.bottom - size).coerceIn(0, max(0, screenH - size))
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
            val x = (s.left + dx).roundToInt().coerceIn(0, max(0, screenW - s.width()))
            val y = (s.top + dy).roundToInt().coerceIn(0, max(0, screenH - s.height()))
            applyRect(Rect(x, y, x + s.width(), y + s.height()))
        }

        private fun dragResize(mask: Int, dx: Float, dy: Float) {
            val s = gestureStart
            val minW = (spec.minWDp * density).toInt()
            val minH = (spec.minHDp * density).toInt()
            val maxW = screenW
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
            if (isMini) {
                iconRect.set(rect)
                iconPlaced = true
                saveIcon(IconPos(rect.left, rect.top))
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
            openMore = { dialog = LiveOverlay.More },
            openShare = { dialog = LiveOverlay.Share },
            openEnd = { dialog = LiveOverlay.End },
            segmentMenu = { dialog = LiveOverlay.SegmentMenu(it) },
            wantKeyboard = { captionPanel.setKeyboard(it) },
        )
    }

    @Composable
    private fun StartRoot(chrome: BarChrome) {
        val mini by startMinimized.collectAsStateWithLifecycle()
        Crossfade(targetState = mini, animationSpec = tween(220), label = "start") { isMini ->
            if (isMini) MinimizedIcon(null, chrome, onExpand = { startMinimized.value = false })
            else IdleBarContent(idleActions, chrome)
        }
    }

    @Composable
    private fun CaptionRoot(chrome: BarChrome) {
        val model = rememberLiveUiModel()
        val mini by controller.barMinimized.collectAsStateWithLifecycle()
        Crossfade(targetState = mini, animationSpec = tween(220), label = "captions") { isMini ->
            when {
                isMini -> MinimizedIcon(model, chrome, onExpand = { controller.setBarMinimized(false) })
                model != null -> CaptionBarContent(model, actions, chrome)
            }
        }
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
