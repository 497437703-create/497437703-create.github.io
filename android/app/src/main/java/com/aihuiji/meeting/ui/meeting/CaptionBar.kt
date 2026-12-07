package com.aihuiji.meeting.ui.meeting

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.SubtitlesOff
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aihuiji.meeting.R
import com.aihuiji.meeting.core.model.CaptionRows
import com.aihuiji.meeting.core.model.CaptionSize
import com.aihuiji.meeting.core.model.Lang
import com.aihuiji.meeting.core.model.Mark
import com.aihuiji.meeting.core.model.MarkTag
import com.aihuiji.meeting.core.model.Segment
import com.aihuiji.meeting.core.model.TranslationDisplay
import com.aihuiji.meeting.core.model.formatClock
import com.aihuiji.meeting.ui.components.BigSwitch
import com.aihuiji.meeting.ui.components.BrandLogo
import com.aihuiji.meeting.ui.components.Chip
import com.aihuiji.meeting.ui.components.Waveform
import com.aihuiji.meeting.ui.components.glass
import com.aihuiji.meeting.ui.components.pressable
import com.aihuiji.meeting.ui.labels.Labels
import com.aihuiji.meeting.ui.theme.Palette
import com.aihuiji.meeting.ui.theme.Type

const val EDGE_L = 1
const val EDGE_T = 2
const val EDGE_R = 4
const val EDGE_B = 8
const val EDGE_ALL = EDGE_L or EDGE_T or EDGE_R or EDGE_B

/** Transparent ring around the bar that carries the resize grips; the visible surface is inset by this much. */
val BarRing = 24.dp
private val EdgeGrab = 34.dp
private val CornerGrab = 52.dp

/**
 * How the host window moves and resizes the bar. The overlay service implements all edges; the in-app
 * fallback only lets the user drag the top edge.
 */
class BarChrome(
    val edges: Int,
    val move: @Composable (onTap: (() -> Unit)?) -> Modifier,
    val resize: @Composable (mask: Int) -> Modifier,
)

class BarActions(
    val minimize: () -> Unit,
    val openEnd: () -> Unit,
    val segmentMenu: (Segment) -> Unit,
    val wantKeyboard: (Boolean) -> Unit,
    val enterFullscreen: () -> Unit = {},
    val exitFullscreen: () -> Unit = {},
)

internal enum class BarMenu { LANGUAGE, FONT }

@Composable
internal fun BarIcon(icon: ImageVector, description: String, onClick: () -> Unit, selected: Boolean = false, tint: Color = Palette.Text1) {
    Box(
        Modifier
            .size(60.dp)
            .clip(CircleShape)
            .then(
                if (selected) Modifier.background(Palette.Brand500.copy(alpha = 0.85f))
                else Modifier.glass(radius = 30.dp, alpha = 0.72f),
            )
            .pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(32.dp))
    }
}

@Composable
internal fun BarPill(
    icon: ImageVector,
    text: String?,
    onClick: () -> Unit,
    active: Boolean = false,
    enabled: Boolean = true,
    chevron: Boolean = true,
    dot: Boolean = false,
) {
    Row(
        Modifier
            .height(60.dp)
            .clip(CircleShape)
            .then(
                if (active) Modifier.background(Palette.Brand500.copy(alpha = 0.45f))
                else Modifier.glass(radius = 30.dp, alpha = 0.72f),
            )
            .alpha(if (enabled) 1f else 0.4f)
            .pressable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Icon(icon, null, tint = Palette.Text1, modifier = Modifier.size(30.dp))
            if (dot) Box(Modifier.align(Alignment.TopEnd).size(10.dp).clip(CircleShape).background(Palette.Success))
        }
        if (text != null) {
            Spacer(Modifier.width(8.dp))
            Text(text, style = Type.Chip, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
        }
        if (chevron) Icon(Icons.Outlined.KeyboardArrowDown, null, tint = Palette.Text2, modifier = Modifier.size(26.dp))
    }
}

@Composable
internal fun BarDivider() {
    Box(Modifier.padding(horizontal = 8.dp).width(1.dp).height(32.dp).background(Palette.Stroke))
}

@Composable
internal fun BarListening(model: LiveUiModel) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Waveform(level = if (model.live.isPaused) 0f else 0.4f, maxHeight = 56.dp, barWidth = 9.dp, gap = 7.dp)
        Spacer(Modifier.width(24.dp))
        Text(
            stringResource(if (model.live.isPaused) R.string.paused_hint else R.string.listening_hint),
            style = Type.TitleM,
            color = Palette.Text2,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LanguageMenu(model: LiveUiModel) {
    val live = model.live
    val primary = live.record.primaryLang
    val fallbackTarget = if (primary == Lang.EN) Lang.ZH else Lang.EN
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.more_translation), style = Type.Label)
            Spacer(Modifier.width(20.dp))
            BigSwitch(live.translationEnabled, { model.controller.setTranslation(it, live.targetLangs.ifEmpty { listOf(fallbackTarget) }) })
            Spacer(Modifier.width(32.dp))
            Text(
                stringResource(R.string.bar_recognition, if (live.record.autoDetect) stringResource(R.string.lang_auto) else primary.nativeName),
                style = Type.Caption,
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.more_target_lang), style = Type.Caption)
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Lang.entries.filter { it != primary }.forEach { lang ->
                val selected = lang in live.targetLangs
                Chip(lang.nativeName, selected && live.translationEnabled, {
                    // One active target only (bilingual: source + this lang).
                    val next = if (selected) emptyList() else listOf(lang)
                    model.controller.setTranslation(live.translationEnabled || !selected, next)
                })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FontMenu(model: LiveUiModel) {
    Column {
        Text(stringResource(R.string.more_font_size), style = Type.Caption)
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CaptionSize.entries.forEach { size ->
                Chip(stringResource(Labels.size(size)), model.settings.captionSize == size, { model.updateSettings { it.copy(captionSize = size) } })
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(stringResource(R.string.bar_caption_rows), style = Type.Caption)
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CaptionRows.entries.forEach { rows ->
                Chip(
                    stringResource(R.string.bar_rows_n, rows.lines),
                    model.settings.captionRows == rows,
                    { model.updateSettings { it.copy(captionRows = rows) } },
                )
            }
        }
    }
}

// ------------------------------------------------------------------ resize grips

@Composable
internal fun ResizeGrips(chrome: BarChrome, visible: Boolean = true, grab: Dp = EdgeGrab, cornerGrab: Dp = CornerGrab) {
    val e = chrome.edges
    val l = e and EDGE_L != 0
    val t = e and EDGE_T != 0
    val r = e and EDGE_R != 0
    val b = e and EDGE_B != 0
    Box(Modifier.fillMaxSize()) {
        if (visible) Canvas(Modifier.fillMaxSize()) {
            val mid = BarRing.toPx() / 2f
            val stroke = 5.dp.toPx()
            val color = Color(0x70FFFFFF)
            val len = 72.dp.toPx()
            val arc = 40.dp.toPx()
            val w = size.width
            val h = size.height
            if (l) drawLine(color, Offset(mid, h / 2 - len / 2), Offset(mid, h / 2 + len / 2), stroke, StrokeCap.Round)
            if (r) drawLine(color, Offset(w - mid, h / 2 - len / 2), Offset(w - mid, h / 2 + len / 2), stroke, StrokeCap.Round)
            if (t) drawLine(color, Offset(w / 2 - len / 2, mid), Offset(w / 2 + len / 2, mid), stroke, StrokeCap.Round)
            if (b) drawLine(color, Offset(w / 2 - len / 2, h - mid), Offset(w / 2 + len / 2, h - mid), stroke, StrokeCap.Round)
            val box = Size(arc * 2, arc * 2)
            val st = Stroke(width = stroke, cap = StrokeCap.Round)
            if (l && t) drawArc(color, 180f, 90f, false, Offset(mid, mid), box, style = st)
            if (r && t) drawArc(color, 270f, 90f, false, Offset(w - mid - box.width, mid), box, style = st)
            if (r && b) drawArc(color, 0f, 90f, false, Offset(w - mid - box.width, h - mid - box.height), box, style = st)
            if (l && b) drawArc(color, 90f, 90f, false, Offset(mid, h - mid - box.height), box, style = st)
        }
        val padH = if (l || r) cornerGrab else 0.dp
        val padV = if (t || b) cornerGrab else 0.dp
        if (l) Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(grab).padding(vertical = padV).then(chrome.resize(EDGE_L)))
        if (r) Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(grab).padding(vertical = padV).then(chrome.resize(EDGE_R)))
        if (t) Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(grab).padding(horizontal = padH).then(chrome.resize(EDGE_T)))
        if (b) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(grab).padding(horizontal = padH).then(chrome.resize(EDGE_B)))
        if (l && t) Box(Modifier.align(Alignment.TopStart).size(cornerGrab).then(chrome.resize(EDGE_L or EDGE_T)))
        if (r && t) Box(Modifier.align(Alignment.TopEnd).size(cornerGrab).then(chrome.resize(EDGE_R or EDGE_T)))
        if (l && b) Box(Modifier.align(Alignment.BottomStart).size(cornerGrab).then(chrome.resize(EDGE_L or EDGE_B)))
        if (r && b) Box(Modifier.align(Alignment.BottomEnd).size(cornerGrab).then(chrome.resize(EDGE_R or EDGE_B)))
    }
}
