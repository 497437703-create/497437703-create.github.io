package com.aihuiji.meeting.ui.meeting

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aihuiji.meeting.R
import com.aihuiji.meeting.core.model.formatClock
import com.aihuiji.meeting.ui.components.BrandLogo
import com.aihuiji.meeting.ui.components.pressable
import com.aihuiji.meeting.ui.labels.Labels
import com.aihuiji.meeting.ui.theme.LocalUiPrefs
import com.aihuiji.meeting.ui.theme.Palette
import com.aihuiji.meeting.ui.theme.Type
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 转写中 (in-meeting) overlay. Two windows built from the approved 1920 x 1080 mockups, where one mockup pixel is
 * one dp on the 320 dpi 3840 x 2160 panel:
 *  - [CaptionBarContent]: opaque dark caption bar (scheme A v3), no stroke or halo, two caption lines;
 *  - [CaptionControlContent]: the scheme C orb on the right. Tapping it fans a radial menu (暂停 / 语言 / 标准字号 /
 *    最小化 / 关闭) out to its left; 最小化 hides the caption bar and leaves only the orb.
 */
object TranscribingV3 {
    val BarFill = Color(0xFF1A1A2B)
    val BarBorder = Color(0xFF585C6E)
    val BarRadius = 24.dp
    val BarPadX = 31.dp
    /** Room for ~2 bilingual caption blocks (source + translation) with the status chip above. */
    val BarPadY = 16.dp
    val StatusChipTop = 10.dp
    val StatusChipEnd = 16.dp
}

/** Overlay-dp size of the orb window; provided by CaptionBarService from adaptive sizing. */
val LocalOrbWindowDp = compositionLocalOf { 112f }

/** Scheme C (purple to navy) radial menu, measured from the v5.3c expanded mockup. */
object RadialV53 {
    val OrbWindow = 112.dp
    val Orb = 104.dp
    /** Orbit radius and satellite size — larger/readable; extents scale with [LocalOrbWindowDp]. */
    val Radius = 128.dp
    val Item = 72.dp
    val Icon = 36.dp
    val ExtLeft = 280.dp
    val ExtTop = 220.dp
    val ExtBottom = 200.dp
    val PaneGap = 13.dp
    val PaneWidth = 460.dp

    /** Scheme C fill to match the main floating orb (Brand400 → Brand700), not a flat dark disc. */
    val ItemFillTop = Palette.Brand400
    val ItemFillBottom = Palette.Brand700
    val ItemBorder = Color(0x66FFFFFF)
    val ChipFill = Color(0xFF221B37)
    val PaneFill = Color(0xFF252535)
    val PaneBorder = Color(0xFF46485A)
    val Close = Color(0xFFFF8AA8)
    val TimerGray = Color(0xFFBCB9C7)
}

// ------------------------------------------------------------------ caption bar

@Composable
fun CaptionBarContent(model: LiveUiModel, actions: BarActions, chrome: BarChrome, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(TranscribingV3.BarRadius)
    Box(
        modifier
            .fillMaxSize()
            .clip(shape)
            .background(TranscribingV3.BarFill)
            .border(1.dp, TranscribingV3.BarBorder, shape)
            .then(chrome.move(null)),
    ) {
        // Captions sit on the bottom of the window (newest at the bottom); status chip stays top-right
        // so it does not fight the system clock outside the overlay.
        CaptionList(
            segments = model.record.segments,
            speakers = model.speakers,
            activeSpeakerId = model.live.activeSpeakerId,
            style = model.captionStyle(),
            onLongPress = actions.segmentMenu,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 44.dp),
            contentPadding = PaddingValues(
                horizontal = TranscribingV3.BarPadX,
                vertical = TranscribingV3.BarPadY,
            ),
            userScroll = true,
            empty = { BarListening(model) },
        )
        CaptionStatusChip(
            model,
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = TranscribingV3.StatusChipTop, end = TranscribingV3.StatusChipEnd),
        )
        LinkBanner(model.live.link, Modifier.align(Alignment.TopCenter).padding(top = 8.dp))
        ServiceErrorBanner(model.live.serviceError, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp, start = 20.dp, end = 20.dp))
        // Free drag (above) + visible resize grips by default (boss feedback).
        ResizeGrips(chrome, visible = true, grab = 22.dp, cornerGrab = 36.dp)
    }
}

// ------------------------------------------------------------------ orb + radial menu

private data class RadialSlot(val angleDeg: Float)

/** Item centres around the orb, angle measured counter-clockwise from the right. Icon-only: no text beside the satellites. */
private val SlotPause = RadialSlot(90f)
private val SlotLanguage = RadialSlot(135f)
private val SlotFont = RadialSlot(180f)
private val SlotMinimize = RadialSlot(225f)
private val SlotClose = RadialSlot(270f)

/**
 * @param minimized caption bar hidden: the orb is all that is left, and tapping it brings the caption bar back.
 * @param onFit reports the size the content wants (orb window, radial menu and any language / font pane to its left)
 *   and how far the orb sits below the window top, so the host window can grow around the orb and back.
 */
@Composable
fun CaptionControlContent(
    model: LiveUiModel?,
    actions: BarActions,
    chrome: BarChrome,
    minimized: Boolean,
    onRestore: () -> Unit,
    onFit: (widthPx: Int, heightPx: Int, topExtPx: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    var sub by remember { mutableStateOf<BarMenu?>(null) }
    val open = expanded && !minimized && model != null
    LaunchedEffect(open) { if (!open) sub = null }
    LaunchedEffect(minimized) { if (minimized) expanded = false }
    val orbScale = LocalOrbWindowDp.current / RadialV53.OrbWindow.value
    val extTop = (RadialV53.ExtTop.value * orbScale).dp
    val topExtPx = if (open) with(LocalDensity.current) { extTop.roundToPx() } else 0

    Box(modifier.fillMaxSize()) {
        Row(
            Modifier
                .align(Alignment.TopEnd)
                .wrapContentSize(Alignment.TopEnd, unbounded = true)
                .onSizeChanged { onFit(it.width, it.height, topExtPx) },
            verticalAlignment = Alignment.Top,
        ) {
            if (open && sub != null && model != null) {
                PaneCard(Modifier.padding(top = extTop).width(RadialV53.PaneWidth).heightIn(max = 440.dp)) {
                    Box(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                        when (sub) {
                            BarMenu.LANGUAGE -> LanguageMenu(model)
                            BarMenu.FONT -> FontMenu(model)
                            null -> Unit
                        }
                    }
                }
                Spacer(Modifier.width(RadialV53.PaneGap))
            }
            RadialBox(
                model = model,
                chrome = chrome,
                open = open,
                sub = sub,
                onOrb = {
                    when {
                        minimized -> onRestore()
                        model != null -> expanded = !expanded
                    }
                },
                onSub = { sub = if (sub == it) null else it },
                onMinimize = { expanded = false; actions.minimize() },
                onClose = actions.openEnd,
            )
        }
    }
}

@Composable
private fun PaneCard(modifier: Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .clip(shape)
            .background(RadialV53.PaneFill)
            .border(1.dp, RadialV53.PaneBorder, shape),
    ) { content() }
}

@Composable
private fun RadialBox(
    model: LiveUiModel?,
    chrome: BarChrome,
    open: Boolean,
    sub: BarMenu?,
    onOrb: () -> Unit,
    onSub: (BarMenu) -> Unit,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
) {
    val winDp = LocalOrbWindowDp.current
    val win = winDp.dp
    val s = winDp / RadialV53.OrbWindow.value
    // Extents scale with the orb window so satellites (especially 关闭) are never clipped.
    val extLeft = (RadialV53.ExtLeft.value * s).dp
    val extTop = (RadialV53.ExtTop.value * s).dp
    val extBottom = (RadialV53.ExtBottom.value * s).dp
    val w = if (open) extLeft + win else win
    val h = if (open) extTop + win + extBottom else win
    val cx = w.value - win.value / 2f
    val cy = (if (open) extTop.value else 0f) + win.value / 2f
    Box(Modifier.size(w, h)) {
        AnimatedVisibility(open, enter = fadeIn(tween(160)), exit = fadeOut(tween(80))) {
            if (model != null) Box(Modifier.size(w, h)) {
                Connectors(cx, cy, s)
                val paused = model.live.isPaused
                RadialItem(
                    cx, cy, SlotPause,
                    if (paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                    stringResource(if (paused) R.string.action_resume else R.string.action_pause),
                    onClick = { if (paused) model.controller.resume() else model.controller.pause() },
                )
                RadialItem(cx, cy, SlotLanguage, Icons.Outlined.Translate, stringResource(R.string.bar_language), selected = sub == BarMenu.LANGUAGE) { onSub(BarMenu.LANGUAGE) }
                RadialItem(
                    cx, cy, SlotFont, Icons.Outlined.TextFields, stringResource(Labels.barFont(model.settings.captionSize)),
                    selected = sub == BarMenu.FONT,
                ) { onSub(BarMenu.FONT) }
                RadialItem(cx, cy, SlotMinimize, Icons.Outlined.Remove, stringResource(R.string.action_minimize), onClick = onMinimize)
                RadialItem(cx, cy, SlotClose, Icons.Outlined.Close, stringResource(R.string.action_close), tint = RadialV53.Close, onClick = onClose)
            }
        }
        Orb(model, chrome, onOrb, Modifier.offset((cx - win.value / 2f).dp, (cy - win.value / 2f).dp))
    }
}

@Composable
private fun Connectors(cx: Float, cy: Float, scale: Float) {
    Canvas(Modifier.fillMaxSize()) {
        val c = Offset(cx.dp.toPx(), cy.dp.toPx())
        val inner = (RadialV53.Item.value * 0.55f * scale).dp.toPx()
        val outer = (RadialV53.Radius.value * 0.72f * scale).dp.toPx()
        for (slot in listOf(SlotPause, SlotLanguage, SlotFont, SlotMinimize, SlotClose)) {
            val a = slot.angleDeg * PI / 180.0
            val dx = cos(a).toFloat()
            val dy = -sin(a).toFloat()
            drawLine(
                Color(0x40FFFFFF),
                Offset(c.x + dx * inner, c.y + dy * inner),
                Offset(c.x + dx * outer, c.y + dy * outer),
                strokeWidth = 1.dp.toPx(),
            )
        }
    }
}

/** Icon-only satellite; scheme C gradient matches the main orb. */
@Composable
private fun RadialItem(
    cx: Float,
    cy: Float,
    slot: RadialSlot,
    icon: ImageVector,
    label: String,
    tint: Color = Color.White,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val scale = LocalOrbWindowDp.current / RadialV53.OrbWindow.value
    val radius = RadialV53.Radius.value * scale
    val item = (RadialV53.Item.value * scale).coerceAtLeast(56f)
    val iconSize = (RadialV53.Icon.value * scale).coerceAtLeast(28f)
    val a = slot.angleDeg * PI / 180.0
    val ix = cx + radius * cos(a).toFloat()
    val iy = cy - radius * sin(a).toFloat()
    val half = item / 2f
    val fill = if (selected) {
        Brush.verticalGradient(listOf(Palette.Brand400, Palette.Brand700))
    } else {
        Brush.verticalGradient(listOf(RadialV53.ItemFillTop, RadialV53.ItemFillBottom))
    }
    Box(
        Modifier
            .offset((ix - half).dp, (iy - half).dp)
            .size(item.dp)
            .clip(CircleShape)
            .background(fill)
            .border(1.5.dp, RadialV53.ItemBorder, CircleShape)
            .pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = tint, modifier = Modifier.size(iconSize.dp)) }
}

@Composable
private fun Orb(model: LiveUiModel?, chrome: BarChrome, onTap: () -> Unit, modifier: Modifier) {
    val paused = model?.live?.isPaused == true
    val winDp = LocalOrbWindowDp.current
    val scale = winDp / RadialV53.OrbWindow.value
    Box(modifier.size(winDp.dp).then(chrome.move(onTap)), contentAlignment = Alignment.Center) {
        BrandLogo(size = (RadialV53.Orb.value * scale).dp)
        if (paused) Box(
            Modifier.align(Alignment.TopStart).offset(6.dp, 6.dp).size(26.dp).clip(CircleShape)
                .background(RadialV53.ChipFill).border(1.dp, RadialV53.ItemBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Pause, null, tint = Palette.Warning, modifier = Modifier.size(16.dp)) }
    }
}

/** Meeting elapsed / recording chip — lives on the caption bar top-right (not near the system clock). */
@Composable
fun CaptionStatusChip(model: LiveUiModel, modifier: Modifier = Modifier) {
    val paused = model.live.isPaused
    val blink by rememberInfiniteTransition(label = "rec").animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "rec",
    )
    Row(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(RadialV53.ChipFill)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).alpha(if (paused) 1f else blink).background(if (paused) Palette.Warning else Palette.Danger))
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(if (paused) R.string.state_paused else R.string.state_recording),
            style = Type.Label.copy(fontSize = 16.sp),
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            formatClock(model.live.elapsedMs),
            style = Type.Label.copy(fontSize = 16.sp, fontFeatureSettings = "tnum"),
            color = RadialV53.TimerGray,
            maxLines = 1,
            softWrap = false,
        )
    }
}
