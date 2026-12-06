package com.aihuiji.meeting.ui.meeting

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import com.aihuiji.meeting.ui.components.pressable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aihuiji.meeting.R
import com.aihuiji.meeting.container
import com.aihuiji.meeting.core.model.AppSettings
import com.aihuiji.meeting.core.model.CaptionRows
import com.aihuiji.meeting.core.model.CaptionSize
import com.aihuiji.meeting.core.model.Lang
import com.aihuiji.meeting.ui.components.BigSwitch
import com.aihuiji.meeting.ui.components.BrandLogo
import com.aihuiji.meeting.ui.components.Chip
import com.aihuiji.meeting.ui.components.SecondaryButton
import com.aihuiji.meeting.ui.components.StatusPill
import com.aihuiji.meeting.ui.labels.Labels
import com.aihuiji.meeting.ui.theme.Palette
import com.aihuiji.meeting.ui.theme.Type

class IdleActions(
    val start: () -> Unit,
    val openRecords: () -> Unit,
    val openSettings: () -> Unit,
    val openProvision: () -> Unit,
    val openMinutes: (String) -> Unit,
    val takeAway: (String) -> Unit,
    val saveLocal: (String) -> Unit,
    val minimize: () -> Unit,
    val close: () -> Unit,
)

/**
 * The floating window before a meeting runs: the same bar chrome as the live captions, with the single
 * start control, the language / font menus and a way into the saved meetings.
 *
 * @param onMenuSpacePx grow the host overlay upward by this many pixels while a submenu is open
 *   (bottom-docked bars otherwise clip menus that open downward).
 */
@Composable
fun IdleBarContent(
    actions: IdleActions,
    chrome: BarChrome,
    modifier: Modifier = Modifier,
    onMenuSpacePx: (Int) -> Unit = {},
) {
    val container = LocalContext.current.container
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val generation by container.meetingController.generation.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf<BarMenu?>(null) }
    var seenMinutes by remember { mutableStateOf<String?>(null) }
    val update = container.settings::update

    LaunchedEffect(menu) {
        if (menu == null) onMenuSpacePx(0)
    }
    val density = LocalDensity.current
    val menuPadPx = with(density) { 20.dp.roundToPx() }

    val shape = RoundedCornerShape(28.dp)
    Box(modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(BarRing)
                .clip(shape)
                .background(Palette.Bg0.copy(alpha = 0.99f))
                .background(Palette.GlassTopHighlight)
                .border(1.5.dp, Color(0x40FFFFFF), shape),
        ) {
            // Submenus open above the toolbar into free screen space (never below a bottom dock).
            if (menu != null) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val menuShape = RoundedCornerShape(24.dp)
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)
                            .widthIn(max = minOf(780.dp, maxWidth - 24.dp))
                            .heightIn(max = 520.dp)
                            .onSizeChanged { onMenuSpacePx(it.height + menuPadPx) }
                            .clip(menuShape)
                            .background(Palette.Bg2)
                            .border(1.dp, Palette.Stroke, menuShape)
                            .pointerInput(Unit) { detectTapGestures { } }
                            .verticalScroll(rememberScrollState())
                            .padding(24.dp),
                    ) {
                        when (menu) {
                            BarMenu.LANGUAGE -> IdleLanguageMenu(settings, update)
                            BarMenu.FONT -> IdleFontMenu(settings, update)
                            null -> Unit
                        }
                    }
                }
            }
            IdleToolbar(settings, actions, chrome, menu, onMenu = { menu = if (menu == it) null else it }, update = update)
            Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Stroke))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                IdleBody(
                    settings = settings,
                    generation = generation?.takeIf { it.meetingId != seenMinutes },
                    onStart = actions.start,
                    onProvision = actions.openProvision,
                    onMinutes = { id -> seenMinutes = id; actions.openMinutes(id) },
                    onTakeAway = { id -> seenMinutes = id; actions.takeAway(id) },
                    onSaveLocal = actions.saveLocal,
                    onRecords = actions.openRecords,
                )
                if (menu != null) {
                    // Tap body / dimmer to dismiss after setting.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Palette.Bg0.copy(alpha = 0.35f))
                            .pointerInput(Unit) { detectTapGestures { menu = null } },
                    )
                }
            }
        }
        ResizeGrips(chrome)
    }
}

@Composable
private fun IdleToolbar(
    settings: AppSettings,
    actions: IdleActions,
    chrome: BarChrome,
    menu: BarMenu?,
    onMenu: (BarMenu) -> Unit,
    update: ((AppSettings) -> AppSettings) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(88.dp)) {
        val medium = maxWidth >= 1000.dp
        Row(Modifier.fillMaxSize().padding(start = 20.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).fillMaxHeight().then(chrome.move(null)), verticalAlignment = Alignment.CenterVertically) {
                BrandLogo(size = 52.dp)
                Spacer(Modifier.width(12.dp))
                if (medium) {
                    Text(stringResource(R.string.app_name), style = Type.Label.copy(fontSize = 28.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
                    Spacer(Modifier.width(16.dp))
                }
                // 公有云 / 私有云 only; green when vault-ready, amber when needs 手机扫码接入.
                val tokens = LocalContext.current.container.tokens
                val profile = settings.activeProfile
                val ready = remember(profile, settings.provisioned) {
                    profile.isReady { slot -> tokens.has(slot.key(profile.id)) }
                }
                StatusPill(
                    if (ready) profile.resolvedDisplayName()
                    else stringResource(R.string.server_not_ready, profile.resolvedDisplayName()),
                    if (ready) Palette.Success else Palette.Warning,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                val targets = if (settings.translationEnabled) settings.targetLangs.filter { it != settings.primaryLang }.joinToString("·") { it.tag } else ""
                BarPill(
                    icon = Icons.Outlined.Translate,
                    text = if (medium) stringResource(R.string.bar_language) + if (targets.isNotEmpty()) " · $targets" else "" else null,
                    onClick = { onMenu(BarMenu.LANGUAGE) },
                    active = menu == BarMenu.LANGUAGE,
                    dot = settings.translationEnabled,
                )
                BarPill(
                    icon = Icons.Outlined.TextFields,
                    text = if (medium) stringResource(Labels.barFont(settings.captionSize)) else null,
                    onClick = { onMenu(BarMenu.FONT) },
                    active = menu == BarMenu.FONT,
                )
                BarPill(
                    icon = Icons.Outlined.Videocam,
                    text = if (medium) stringResource(R.string.field_remote_audio) else null,
                    onClick = { update { it.copy(remoteAudio = !it.remoteAudio) } },
                    active = settings.remoteAudio,
                    chevron = false,
                )
                BarDivider()
                BarIcon(Icons.Outlined.History, stringResource(R.string.idle_records), actions.openRecords)
                BarIcon(Icons.Outlined.Settings, stringResource(R.string.action_settings), actions.openSettings)
                BarIcon(Icons.Outlined.Remove, stringResource(R.string.action_minimize), actions.minimize)
                BarIcon(Icons.Outlined.Close, stringResource(R.string.idle_close), actions.close)
            }
        }
    }
}

@Composable
private fun IdleBody(
    settings: AppSettings,
    generation: com.aihuiji.meeting.meeting.Generation?,
    onStart: () -> Unit,
    onProvision: () -> Unit,
    onMinutes: (String) -> Unit,
    onTakeAway: (String) -> Unit,
    onSaveLocal: (String) -> Unit,
    onRecords: () -> Unit,
) {
    val tokens = LocalContext.current.container.tokens
    val profile = settings.activeProfile
    val ready = remember(profile, settings.provisioned) { profile.isReady { slot -> tokens.has(slot.key(profile.id)) } }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 32.dp), contentAlignment = Alignment.Center) {
        val room = maxHeight
        val heroHeight = (room * 0.4f).coerceIn(60.dp, 84.dp).let { if (generation != null) minOf(it, maxOf(48.dp, room - 64.dp - HERO_GAP)) else it }
        val heroWidth = minOf(heroHeight * 2.6f, maxWidth)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (!ready && generation == null) {
                // End-user primary path: phone scans device QR (no short Key; no APK camera CTA).
                HeroStartButton(stringResource(R.string.provision_scan_cta), onProvision, heroWidth, heroHeight, ready = false)
            } else {
                HeroStartButton(stringResource(R.string.start_meeting), onStart, heroWidth, heroHeight, ready)
            }
            if (generation == null) {
                if (room >= 250.dp) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        stringResource(
                            when {
                                !ready -> R.string.provision_idle_hint
                                settings.remoteAudio -> R.string.idle_video_on
                                else -> R.string.idle_hint
                            },
                        ),
                        style = Type.Caption,
                        color = Palette.Text2.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            } else {
                Spacer(Modifier.height(HERO_GAP))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    when {
                        generation.error != null -> {
                            Text(stringResource(R.string.idle_failed), style = Type.Label, color = Palette.Warning)
                            SecondaryButton(stringResource(R.string.idle_records), onRecords, height = 64.dp)
                        }
                        generation.done -> {
                            val rowButton = Modifier.width(300.dp)
                            SecondaryButton(stringResource(R.string.idle_view_minutes), { onMinutes(generation.meetingId) }, rowButton, icon = Icons.Outlined.Description, height = 64.dp)
                            SecondaryButton(stringResource(R.string.idle_save_local), { onSaveLocal(generation.meetingId) }, rowButton, icon = Icons.Outlined.SaveAlt, height = 64.dp)
                            SecondaryButton(stringResource(R.string.idle_take_qr), { onTakeAway(generation.meetingId) }, rowButton, icon = Icons.Outlined.QrCode2, height = 64.dp)
                        }
                        else -> Text(
                            stringResource(R.string.idle_generating, (generation.progress * 100).toInt()),
                            style = Type.Label,
                            color = Palette.Brand400,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The one start control: a brand-gradient pill (no outer ring or glow), a mic badge and a label, with a green dot when the backend is ready,
 * so it reads from across the room and is hard to miss with a fingertip.
 */
@Composable
private fun HeroStartButton(label: String, onClick: () -> Unit, width: Dp, height: Dp, ready: Boolean) {
    val shape = RoundedCornerShape(height * 0.3f)
    Row(
        Modifier
            .size(width, height)
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(Color(0xFFA462F0), Palette.Brand500, Palette.Brand700)))
            .background(Palette.GlassTopHighlight)
            .pressable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(height * 0.5f).clip(CircleShape).background(Color(0x33FFFFFF)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Mic, null, tint = Color.White, modifier = Modifier.size(height * 0.32f))
        }
        Spacer(Modifier.width(height * 0.14f))
        Text(
            label,
            style = Type.TitleL.copy(fontSize = (height.value * 0.3f).sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Color.White),
            maxLines = 1,
            softWrap = false,
        )
        if (ready) {
            Spacer(Modifier.width(height * 0.12f))
            Box(
                Modifier
                    .size(height * 0.2f)
                    .clip(CircleShape)
                    .background(Palette.Success),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IdleLanguageMenu(settings: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit) {
    val primary = settings.primaryLang
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.more_translation), style = Type.Label)
            Spacer(Modifier.width(20.dp))
            BigSwitch(settings.translationEnabled, { on ->
                update {
                    val fallback = if (it.primaryLang == Lang.EN) Lang.ZH else Lang.EN
                    val targets = it.targetLangs.filter { l -> l != it.primaryLang }.ifEmpty { listOf(fallback) }
                    it.copy(translationEnabled = on, targetLangs = targets)
                }
            })
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.field_recognition_lang), style = Type.Caption)
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip(stringResource(R.string.lang_auto), settings.autoDetect, { update { it.copy(autoDetect = !it.autoDetect) } })
            Lang.entries.forEach { lang ->
                Chip(lang.nativeName, primary == lang, {
                    update { it.copy(primaryLang = lang, targetLangs = it.targetLangs.filter { l -> l != lang }) }
                })
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.more_target_lang), style = Type.Caption)
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Lang.entries.filter { it != primary }.forEach { lang ->
                val selected = lang in settings.targetLangs
                Chip(lang.nativeName, selected && settings.translationEnabled, {
                    update {
                        val next = if (selected) emptyList() else listOf(lang)
                        it.copy(targetLangs = next, translationEnabled = it.translationEnabled || !selected)
                    }
                })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IdleFontMenu(settings: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit) {
    Column {
        Text(stringResource(R.string.more_font_size), style = Type.Caption)
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CaptionSize.entries.forEach { size ->
                Chip(stringResource(Labels.size(size)), settings.captionSize == size, { update { it.copy(captionSize = size) } })
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(stringResource(R.string.bar_caption_rows), style = Type.Caption)
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CaptionRows.entries.forEach { rows ->
                Chip(
                    stringResource(R.string.bar_rows_n, rows.lines),
                    settings.captionRows == rows,
                    { update { it.copy(captionRows = rows) } },
                )
            }
        }
    }
}

// Gap kept between the start button and the post-meeting buttons.
private val HERO_GAP = 24.dp
