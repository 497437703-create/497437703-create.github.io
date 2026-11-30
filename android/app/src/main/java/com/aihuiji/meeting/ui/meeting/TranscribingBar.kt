package com.aihuiji.meeting.ui.meeting

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.KeyboardArrowDown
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aihuiji.meeting.R
import com.aihuiji.meeting.core.model.Mark
import com.aihuiji.meeting.core.model.MarkTag
import com.aihuiji.meeting.core.model.TranslationDisplay
import com.aihuiji.meeting.core.model.formatClock
import com.aihuiji.meeting.ui.components.BrandLogo
import com.aihuiji.meeting.ui.components.pressable
import com.aihuiji.meeting.ui.labels.Labels
import com.aihuiji.meeting.ui.theme.Palette
import com.aihuiji.meeting.ui.theme.Type

/**
 * 转写中 (in-meeting) overlay, scheme A v3. Two windows built from the approved 1920 × 1080 mockup, where one
 * mockup pixel is one dp on the 320 dpi 3840 × 2160 panel:
 *  - [CaptionBarContent]: opaque dark caption bar, no stroke or halo, two caption lines;
 *  - [CaptionControlContent]: small control panel on the right; 更多 opens a flyout to the left.
 */
object TranscribingV3 {
    val BarFill = Color(0xFF1A1A2B)
    val BarBorder = Color(0xFF585C6E)
    val BarRadius = 24.dp
    val BarPadX = 31.dp
    /** (187 dp bar − 2 lines × 68 dp pitch) / 2. */
    val BarPadY = 25.dp

    val PanelFill = Color(0xFF252535)
    val PanelBorder = Color(0xFF46485A)
    val PanelRadius = 20.dp
    val ChipFill = Color(0xFF221B37)
    val Divider = Color(0xFF464859)
    val Close = Color(0xFFFD5B79)
    val TimerGray = Color(0xFFBCB9C7)
    val Dim = Color(0xFF787887)

    /** Flyout sits level with the 更多 row and one gap to the left of the panel. */
    val FlyoutTop = 93.dp
    val FlyoutWidth = 181.dp
    val PaneGap = 13.dp
}

private enum class Pane { NONE, MORE, NOTES }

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

// ------------------------------------------------------------------ control panel

/**
 * @param onFit reports the size the content wants (panel plus any flyout / notes pane to its left) in pixels, so
 *   the host window can grow to the left and back; the panel itself never moves.
 */
@Composable
fun CaptionControlContent(
    model: LiveUiModel,
    actions: BarActions,
    chrome: BarChrome,
    onFit: (widthPx: Int, heightPx: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pane by remember { mutableStateOf(Pane.NONE) }
    var sub by remember { mutableStateOf<BarMenu?>(null) }
    var lastMark by remember { mutableStateOf<Mark?>(null) }
    LaunchedEffect(pane) { actions.wantKeyboard(pane == Pane.NOTES) }
    DisposableEffect(Unit) { onDispose { actions.wantKeyboard(false) } }

    Box(modifier.fillMaxSize()) {
        Row(
            Modifier
                .align(Alignment.TopEnd)
                .wrapContentSize(Alignment.TopEnd, unbounded = true)
                .onSizeChanged { onFit(it.width, it.height) },
            verticalAlignment = Alignment.Top,
        ) {
            when {
                pane == Pane.NOTES -> {
                    PaneCard(Modifier.width(480.dp).height(420.dp)) {
                        NotesPanel(model, Modifier.fillMaxSize().padding(18.dp), onClose = { pane = Pane.NONE })
                    }
                    Spacer(Modifier.width(TranscribingV3.PaneGap))
                }
                pane == Pane.MORE -> {
                    if (sub != null) {
                        PaneCard(Modifier.padding(top = TranscribingV3.FlyoutTop).width(460.dp)) {
                            Box(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                                when (sub) {
                                    BarMenu.LANGUAGE -> LanguageMenu(model)
                                    BarMenu.FONT -> FontMenu(model)
                                    null -> Unit
                                }
                            }
                        }
                        Spacer(Modifier.width(TranscribingV3.PaneGap))
                    }
                    Flyout(model, sub, onSub = { sub = if (sub == it) null else it })
                    Spacer(Modifier.width(TranscribingV3.PaneGap))
                }
                lastMark != null -> {
                    lastMark?.let { mark ->
                        MarkFeedback(
                            mark = mark,
                            onRetag = { tag: MarkTag -> model.controller.retagMark(mark.id, tag); lastMark = mark.copy(tag = tag) },
                            onDismiss = { lastMark = null },
                            modifier = Modifier.padding(top = 56.dp),
                        )
                    }
                    Spacer(Modifier.width(TranscribingV3.PaneGap))
                }
            }
            ControlPanel(
                model = model,
                actions = actions,
                chrome = chrome,
                notesOpen = pane == Pane.NOTES,
                moreOpen = pane == Pane.MORE,
                onNotes = { pane = if (pane == Pane.NOTES) Pane.NONE else Pane.NOTES; sub = null },
                onMore = { pane = if (pane == Pane.MORE) Pane.NONE else Pane.MORE; sub = null },
                onMark = { lastMark = model.controller.addMark(MarkTag.KEY) },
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
            .background(TranscribingV3.PanelFill)
            .border(1.dp, TranscribingV3.PanelBorder, shape),
    ) { content() }
}

@Composable
private fun ControlPanel(
    model: LiveUiModel,
    actions: BarActions,
    chrome: BarChrome,
    notesOpen: Boolean,
    moreOpen: Boolean,
    onNotes: () -> Unit,
    onMore: () -> Unit,
    onMark: () -> Unit,
) {
    val paused = model.live.isPaused
    val shape = RoundedCornerShape(TranscribingV3.PanelRadius)
    Column(
        Modifier
            .size(278.dp, 208.dp)
            .clip(shape)
            .background(TranscribingV3.PanelFill)
            .border(1.dp, TranscribingV3.PanelBorder, shape),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().height(66.dp).then(chrome.move(null)),
        ) {
            Box(
                Modifier.align(Alignment.TopCenter).padding(top = 8.dp).size(32.dp, 3.dp)
                    .clip(RoundedCornerShape(2.dp)).background(Color(0xFF8D8E9C)),
            )
            Row(
                Modifier.fillMaxSize().padding(start = 16.dp, end = 6.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BrandLogo(size = 50.dp)
                Spacer(Modifier.width(14.dp))
                Text(stringResource(R.string.app_name), style = Type.Label.copy(fontSize = 24.sp), maxLines = 1, softWrap = false)
                Spacer(Modifier.weight(1f))
                WindowButton(Icons.Outlined.Remove, stringResource(R.string.action_minimize), Palette.Text1, actions.minimize)
                WindowButton(Icons.Outlined.Close, stringResource(R.string.action_end_meeting), TranscribingV3.Close, actions.openEnd)
            }
        }
        StatusChip(model)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.width(242.dp).height(1.dp).background(TranscribingV3.Divider))
        Row(
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (paused) {
                PanelAction(Icons.Outlined.PlayArrow, stringResource(R.string.action_resume), true, model.controller::resume)
            } else {
                PanelAction(Icons.Outlined.Pause, stringResource(R.string.action_pause), false, model.controller::pause)
            }
            PanelAction(Icons.Outlined.Flag, stringResource(R.string.action_mark), false, onMark)
            PanelAction(Icons.Outlined.EditNote, stringResource(R.string.action_notes), notesOpen, onNotes)
            PanelAction(Icons.Outlined.Tune, stringResource(R.string.action_more), moreOpen, onMore)
        }
    }
}

@Composable
private fun WindowButton(icon: ImageVector, description: String, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = tint, modifier = Modifier.size(24.dp)) }
}

@Composable
private fun PanelAction(icon: ImageVector, description: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(56.dp, 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .then(if (selected) Modifier.background(Palette.Brand500.copy(alpha = 0.8f)) else Modifier)
            .pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = Palette.Text1, modifier = Modifier.size(28.dp)) }
}

@Composable
private fun StatusChip(model: LiveUiModel) {
    val paused = model.live.isPaused
    val blink by rememberInfiniteTransition(label = "rec").animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "rec",
    )
    Row(
        Modifier
            .height(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(TranscribingV3.ChipFill)
            .padding(horizontal = 16.dp),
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
            color = TranscribingV3.TimerGray,
            maxLines = 1,
            softWrap = false,
        )
    }
}

// ------------------------------------------------------------------ 更多 flyout

@Composable
private fun Flyout(model: LiveUiModel, sub: BarMenu?, onSub: (BarMenu) -> Unit) {
    val live = model.live
    val canToggle = live.translationEnabled && live.targetLangs.isNotEmpty()
    val showOriginal = model.settings.translationDisplay != TranslationDisplay.TRANSLATION_ONLY || !canToggle
    PaneCard(Modifier.padding(top = TranscribingV3.FlyoutTop).width(TranscribingV3.FlyoutWidth)) {
        Column(Modifier.padding(vertical = 8.dp)) {
            FlyoutRow(Icons.Outlined.Translate, stringResource(R.string.bar_language), chevron = true, active = sub == BarMenu.LANGUAGE) { onSub(BarMenu.LANGUAGE) }
            FlyoutRow(
                Icons.Outlined.TextFields,
                stringResource(Labels.barFont(model.settings.captionSize)),
                chevron = true,
                active = sub == BarMenu.FONT,
            ) { onSub(BarMenu.FONT) }
            FlyoutRow(
                if (showOriginal) Icons.Outlined.Subtitles else Icons.Outlined.SubtitlesOff,
                stringResource(if (showOriginal) R.string.bar_hide_original else R.string.bar_show_original),
                enabled = canToggle,
            ) {
                model.updateSettings {
                    it.copy(translationDisplay = if (showOriginal) TranslationDisplay.TRANSLATION_ONLY else TranslationDisplay.INTERLEAVED)
                }
            }
        }
    }
}

@Composable
private fun FlyoutRow(
    icon: ImageVector,
    label: String,
    chevron: Boolean = false,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val tint = if (enabled) Palette.Text1 else TranscribingV3.Dim
    Row(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .then(if (active) Modifier.background(Palette.Brand500.copy(alpha = 0.3f)) else Modifier)
            .pressable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = Type.Label.copy(fontSize = 18.sp), color = tint, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
        if (chevron) Icon(Icons.Outlined.KeyboardArrowDown, null, tint = Palette.Text2, modifier = Modifier.size(18.dp))
    }
}
