package com.aihuiji.meeting.ui.meeting

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aihuiji.meeting.R
import com.aihuiji.meeting.core.model.Lang
import com.aihuiji.meeting.core.model.Segment
import com.aihuiji.meeting.core.model.Speaker
import com.aihuiji.meeting.core.model.TranslationDisplay
import com.aihuiji.meeting.core.model.formatClock
import com.aihuiji.meeting.ui.components.StatusPill
import com.aihuiji.meeting.ui.components.pressable
import com.aihuiji.meeting.ui.labels.Labels
import com.aihuiji.meeting.ui.theme.Palette
import com.aihuiji.meeting.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Full-bleed bilingual reading mode for conference displays.
 * Upper region = source / original; lower region = translation.
 * Does not replace the floating caption bar — enter/exit toggles this mode only.
 */
@Composable
fun FullscreenCaptionContent(
    model: LiveUiModel,
    actions: BarActions,
    modifier: Modifier = Modifier,
) {
    val sizeSp = CaptionSizing.fullscreen(model.screenClass, model.settings.captionSize)
    val translationOn = model.live.translationEnabled
    val target = model.live.targetLangs.firstOrNull()
    val segments = model.record.segments
    val speakers = model.speakers

    Box(
        modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF120E1F), Palette.Bg0, Color(0xFF0A0812)),
                ),
            ),
    ) {
        Column(Modifier.fillMaxSize()) {
            FullscreenChrome(model, actions)
            // Dominant upper region for source; lower half for translation.
            Box(
                Modifier
                    .weight(1.12f)
                    .fillMaxWidth()
                    .padding(horizontal = 48.dp),
            ) {
                FullscreenPane(
                    label = stringResource(R.string.fullscreen_source),
                    labelColor = Palette.Text2,
                    segments = segments,
                    speakers = speakers,
                    activeSpeakerId = model.live.activeSpeakerId,
                    sizeSp = sizeSp,
                    pane = FullscreenPaneKind.SOURCE,
                    translationOn = translationOn,
                    target = target,
                    display = model.settings.translationDisplay,
                    showAvatars = model.settings.showAvatars,
                    showTimestamps = model.settings.showTimestamps,
                    onLongPress = actions.segmentMenu,
                    empty = { FullscreenListening(model) },
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .padding(horizontal = 64.dp)
                    .background(Palette.Stroke),
            )
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 48.dp),
            ) {
                FullscreenPane(
                    label = stringResource(R.string.fullscreen_translation),
                    labelColor = Palette.TextTrans.copy(alpha = 0.85f),
                    segments = segments,
                    speakers = speakers,
                    activeSpeakerId = model.live.activeSpeakerId,
                    sizeSp = (sizeSp - 4).coerceAtLeast(36),
                    pane = FullscreenPaneKind.TRANSLATION,
                    translationOn = translationOn,
                    target = target,
                    display = model.settings.translationDisplay,
                    showAvatars = false,
                    showTimestamps = false,
                    onLongPress = actions.segmentMenu,
                    empty = {
                        Text(
                            stringResource(
                                if (translationOn) R.string.translation_pending else R.string.fullscreen_translation_off,
                            ),
                            style = Type.TitleM,
                            color = Palette.Text2,
                        )
                    },
                )
            }
        }
        LinkBanner(model.live.link, Modifier.align(Alignment.TopCenter).padding(top = 72.dp))
        ServiceErrorBanner(
            model.live.serviceError,
            Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp, start = 48.dp, end = 48.dp),
        )
    }
}

@Composable
private fun FullscreenChrome(model: LiveUiModel, actions: BarActions) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 36.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CaptionStatusChip(model)
        Spacer(Modifier.weight(1f))
        // Large, landscape-friendly exit — primary escape from reading mode on MC G1.
        Row(
            Modifier
                .height(72.dp)
                .widthIn(min = 220.dp)
                .clip(RoundedCornerShape(36.dp))
                .background(Palette.Bg2.copy(alpha = 0.92f))
                .border(1.dp, Palette.Stroke, RoundedCornerShape(36.dp))
                .pressable(onClick = actions.exitFullscreen)
                .padding(horizontal = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                Icons.Outlined.FullscreenExit,
                contentDescription = stringResource(R.string.action_exit_fullscreen),
                tint = Palette.Text1,
                modifier = Modifier.size(34.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.action_exit_fullscreen),
                style = Type.Label.copy(fontSize = 24.sp),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun FullscreenListening(model: LiveUiModel) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(if (model.live.isPaused) R.string.paused_hint else R.string.listening_hint),
            style = Type.TitleL,
            color = Palette.Text2,
        )
    }
}

private enum class FullscreenPaneKind { SOURCE, TRANSLATION }

@Composable
private fun FullscreenPane(
    label: String,
    labelColor: Color,
    segments: List<Segment>,
    speakers: Map<String, Speaker>,
    activeSpeakerId: String?,
    sizeSp: Int,
    pane: FullscreenPaneKind,
    translationOn: Boolean,
    target: Lang?,
    display: TranslationDisplay,
    showAvatars: Boolean,
    showTimestamps: Boolean,
    onLongPress: (Segment) -> Unit,
    empty: @Composable () -> Unit,
) {
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var following by remember { mutableStateOf(true) }
    val atBottom by remember { derivedStateOf { state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset < 8 } }
    LaunchedEffect(state) {
        state.interactionSource.interactions.collectLatest { interaction ->
            when (interaction) {
                is DragInteraction.Start -> following = false
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    if (!atBottom) delay(5_000)
                    following = true
                }
            }
        }
    }
    LaunchedEffect(segments.size, following) {
        if (following && segments.isNotEmpty()) state.animateScrollToItem(0)
    }
    val newestFirst = remember(segments) { segments.asReversed() }

    Box(Modifier.fillMaxSize()) {
        Text(
            label,
            style = Type.Caption.copy(fontSize = 20.sp, fontWeight = FontWeight.Medium),
            color = labelColor,
            modifier = Modifier.align(Alignment.TopStart).padding(top = 8.dp, bottom = 12.dp),
        )
        if (segments.isEmpty()) {
            Box(
                Modifier.fillMaxSize().padding(top = 40.dp),
                contentAlignment = Alignment.CenterStart,
            ) { empty() }
        }
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize().padding(top = 40.dp),
            contentPadding = PaddingValues(bottom = 24.dp, top = 8.dp),
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(22.dp, Alignment.Bottom),
        ) {
            items(newestFirst, key = { it.id + pane.name }) { seg ->
                when (pane) {
                    FullscreenPaneKind.SOURCE -> FullscreenSourceLine(
                        segment = seg,
                        speaker = speakers[seg.speakerId],
                        active = seg.speakerId == activeSpeakerId && !seg.isFinal,
                        sizeSp = sizeSp,
                        showAvatars = showAvatars,
                        showTimestamps = showTimestamps,
                        hideWhenTranslationOnly = display == TranslationDisplay.TRANSLATION_ONLY && translationOn && target != null,
                        onLongPress = { onLongPress(seg) },
                    )
                    FullscreenPaneKind.TRANSLATION -> FullscreenTranslationLine(
                        segment = seg,
                        sizeSp = sizeSp,
                        translationOn = translationOn,
                        target = target,
                        onLongPress = { onLongPress(seg) },
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = !following,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
        ) {
            StatusPill(
                text = stringResource(R.string.back_to_latest),
                color = Palette.Brand400,
                icon = Icons.Outlined.ArrowDownward,
                onClick = {
                    following = true
                    scope.launch { if (segments.isNotEmpty()) state.animateScrollToItem(0) }
                },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FullscreenSourceLine(
    segment: Segment,
    speaker: Speaker?,
    active: Boolean,
    sizeSp: Int,
    showAvatars: Boolean,
    showTimestamps: Boolean,
    hideWhenTranslationOnly: Boolean,
    onLongPress: () -> Unit,
) {
    if (hideWhenTranslationOnly) return
    val base = Type.Body.copy(
        fontSize = sizeSp.sp,
        lineHeight = (sizeSp * 1.45f).sp,
        fontWeight = FontWeight.Medium,
    )
    Column(
        Modifier
            .fillMaxWidth()
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
                onLongClick = onLongPress,
            ),
    ) {
        if (showAvatars || showTimestamps) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showAvatars) {
                    Text(
                        Labels.speakerName(speaker),
                        style = Type.TitleM.copy(fontSize = (sizeSp * 0.55f).sp),
                        color = Palette.speaker(speaker?.colorIndex ?: 0),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (showTimestamps) {
                    Text(
                        formatClock(segment.startMs),
                        style = Type.Caption.copy(fontFeatureSettings = "tnum", fontSize = (sizeSp * 0.4f).sp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Text(
            buildAnnotatedString {
                if (segment.isFinal) append(segment.text)
                else {
                    withStyle(SpanStyle(color = Palette.Text2)) { append(segment.text) }
                    withStyle(SpanStyle(color = Palette.Brand400)) { append("▍") }
                }
            },
            style = base,
            color = Palette.Text1,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FullscreenTranslationLine(
    segment: Segment,
    sizeSp: Int,
    translationOn: Boolean,
    target: Lang?,
    onLongPress: () -> Unit,
) {
    if (!translationOn || target == null || target == segment.lang) return
    val text = segment.translations[target]
    val pending = stringResource(R.string.translation_pending)
    val base = Type.Body.copy(
        fontSize = sizeSp.sp,
        lineHeight = (sizeSp * 1.45f).sp,
        fontWeight = FontWeight.Normal,
    )
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
                onLongClick = onLongPress,
            ),
    ) {
        Box(
            Modifier
                .padding(top = 6.dp)
                .width(6.dp)
                .height((sizeSp * 1.2f).dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Palette.Brand500),
        )
        Spacer(Modifier.width(18.dp))
        Text(
            buildAnnotatedString {
                withStyle(
                    SpanStyle(
                        fontSize = (sizeSp * 0.42f).sp,
                        fontWeight = FontWeight.Bold,
                        color = Palette.TextTrans.copy(alpha = 0.75f),
                    ),
                ) { append(target.tag + "  ") }
                if (text != null) append(text)
                else withStyle(SpanStyle(color = Palette.TextTrans.copy(alpha = 0.45f))) { append(pending) }
            },
            style = base,
            color = Palette.TextTrans,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Compact fullscreen entry control shown on the floating caption bar (landscape-friendly). */
@Composable
fun CaptionFullscreenButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(RadialV53.ChipFill)
            .pressable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Fullscreen,
            contentDescription = stringResource(R.string.action_fullscreen),
            tint = Palette.Text1,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(R.string.action_fullscreen),
            style = Type.Label.copy(fontSize = 16.sp),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
    }
}
