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
    /** (187 dp bar - 2 lines x 68 dp pitch) / 2. */
    val BarPadY = 25.dp
}

/** Scheme C (purple to navy) radial menu, measured from the v5.3c expanded mockup. */
object RadialV53 {
    val OrbWindow = 136.dp
    val Orb = 104.dp
    val Radius = 112.dp
    val Item = 56.dp
    val ExtLeft = 240.dp
    val ExtTop = 190.dp
    val ExtBottom = 130.dp
    val PaneGap = 13.dp
    val PaneWidth = 460.dp

    val ItemFill = Color(0xFF2B2760)
    val ItemBorder = Color(0x80B9A6F5)
    val LabelFill = Color(0xF21A1A2B)
    val ChipFill = Color(0xFF221B37)
    val PaneFill = Color(0xFF252535)
    val PaneBorder = Color(0xFF46485A)
    val Halo = Color(0xFFC9A9FF)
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
        CaptionList(
            segments = model.record.segments,
            speakers = model.speakers,
            activeSpeakerId = model.live.activeSpeakerId,
            style = model.captionStyle(),
            onLongPress = actions.segmentMenu,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = TranscribingV3.BarPadX, vertical = TranscribingV3.BarPadY),
            userScroll = false,
            empty = { BarListening(model) },
        )
        LinkBanner(model.live.link, Modifier.align(Alignment.TopCenter).padding(top = 8.dp))
        ServiceErrorBanner(model.live.serviceError, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp, start = 20.dp, end = 20.dp))
        ResizeGrips(chrome, visible = false, grab = 18.dp, cornerGrab = 30.dp)
    }
}

// ------------------------------------------------------------------ orb + radial menu

private data class RadialSlot(val angleDeg: Float, val labelDx: Float, val labelDy: Float)

/** Item centres around the orb (angle measured counter-clockwise from the right) and where each label sits. */
private val SlotPause = RadialSlot(90f, 0f, -52f)
private val SlotLanguage = RadialSlot(135f, -49f, -47f)
private val SlotFont = RadialSlot(180f, -86f, 0f)
private val SlotMinimize = RadialSlot(225f, -52f, 51f)
private val SlotClose = RadialSlot(270f, 0f, 53f)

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
    val topExtPx = if (open) with(LocalDensity.current) { RadialV53.ExtTop.roundToPx() } else 0

    Box(modifier.fillMaxSize()) {
        Row(
            Modifier
                .align(Alignment.TopEnd)
                .wrapContentSize(Alignment.TopEnd, unbounded = true)
                .onSizeChanged { onFit(it.width, it.height, topExtPx) },
            verticalAlignment = Alignment.Top,
        ) {
            if (open && sub != null && model != null) {
                PaneCard(Modifier.padding(top = RadialV53.ExtTop).width(RadialV53.PaneWidth).heightIn(max = 440.dp)) {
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
    val win = RadialV53.OrbWindow
    val w = if (open) RadialV53.ExtLeft + win else win
    val h = if (open) RadialV53.ExtTop + win + RadialV53.ExtBottom else win
    val cx = w.value - win.value / 2f
    val cy = (if (open) RadialV53.ExtTop.value else 0f) + win.value / 2f
    Box(Modifier.size(w, h)) {
        AnimatedVisibility(open, enter = fadeIn(tween(160)), exit = fadeOut(tween(80))) {
            if (model != null) Box(Modifier.size(w, h)) {
                Connectors(cx, cy)
                StatusChip(model, Modifier.align(Alignment.TopEnd).padding(end = 16.dp, top = (cy - 245f).coerceAtLeast(0f).dp))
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
private fun Connectors(cx: Float, cy: Float) {
    Canvas(Modifier.fillMaxSize()) {
        val c = Offset(cx.dp.toPx(), cy.dp.toPx())
        for (slot in listOf(SlotPause, SlotLanguage, SlotFont, SlotMinimize, SlotClose)) {
            val a = slot.angleDeg * PI / 180.0
            val dx = cos(a).toFloat()
            val dy = -sin(a).toFloat()
            drawLine(
                Color(0x40FFFFFF),
                Offset(c.x + dx * 56.dp.toPx(), c.y + dy * 56.dp.toPx()),
                Offset(c.x + dx * 84.dp.toPx(), c.y + dy * 84.dp.toPx()),
                strokeWidth = 1.dp.toPx(),
            )
        }
    }
}

/** A round action at [slot] around the orb with its dark label pill. Both are centred on their anchor points. */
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
    val a = slot.angleDeg * PI / 180.0
    val ix = cx + RadialV53.Radius.value * cos(a).toFloat()
    val iy = cy - RadialV53.Radius.value * sin(a).toFloat()
    val half = RadialV53.Item.value / 2f
    Box(
        Modifier
            .offset((ix - half).dp, (iy - half).dp)
            .size(RadialV53.Item)
            .clip(CircleShape)
            .background(if (selected) Palette.Brand500 else RadialV53.ItemFill)
            .border(1.dp, RadialV53.ItemBorder, CircleShape)
            .pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = tint, modifier = Modifier.size(28.dp)) }
    Box(Modifier.offset((ix + slot.labelDx).dp, (iy + slot.labelDy).dp).size(0.dp), contentAlignment = Alignment.Center) {
        Text(
            label,
            style = Type.Label.copy(fontSize = 17.sp),
            color = Color.White,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .wrapContentSize(unbounded = true)
                .clip(RoundedCornerShape(13.dp))
                .background(RadialV53.LabelFill)
                .padding(horizontal = 12.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun Orb(model: LiveUiModel?, chrome: BarChrome, onTap: () -> Unit, modifier: Modifier) {
    val paused = model?.live?.isPaused == true
    val reduce = LocalUiPrefs.current.reduceMotion
    val level by animateFloatAsState(if (paused) 0f else model?.level() ?: 0.12f, tween(140), label = "orbLevel")
    val breathe by rememberInfiniteTransition(label = "orb").animateFloat(
        0.85f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "breathe",
    )
    val glow = if (reduce || paused) 0.85f else breathe
    Box(modifier.size(RadialV53.OrbWindow).then(chrome.move(onTap)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.width / 2f
            drawCircle(
                Brush.radialGradient(
                    listOf(RadialV53.Halo.copy(alpha = (0.30f + 0.25f * level) * glow), RadialV53.Halo.copy(alpha = 0.10f * glow), Color.Transparent),
                    center = c,
                    radius = r,
                ),
                radius = r,
                center = c,
            )
            drawCircle(RadialV53.Halo.copy(alpha = 0.22f * glow), radius = r * 0.9f, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
        }
        BrandLogo(size = RadialV53.Orb)
        if (paused) Box(
            Modifier.align(Alignment.TopStart).offset(20.dp, 20.dp).size(26.dp).clip(CircleShape)
                .background(RadialV53.ChipFill).border(1.dp, RadialV53.ItemBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Pause, null, tint = Palette.Warning, modifier = Modifier.size(16.dp)) }
    }
}

@Composable
private fun StatusChip(model: LiveUiModel, modifier: Modifier) {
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
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).alpha(if (paused) 1f else blink).background(if (paused) Palette.Warning else Palette.Danger))
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(if (paused) R.string.state_paused else R.string.state_recording),
            style = Type.Label.copy(fontSize = 19.sp),
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            formatClock(model.live.elapsedMs),
            style = Type.Label.copy(fontSize = 19.sp, fontFeatureSettings = "tnum"),
            color = RadialV53.TimerGray,
            maxLines = 1,
            softWrap = false,
        )
    }
}
