package com.aihuiji.meeting.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Settings
import com.aihuiji.meeting.core.model.MeetingMode
import com.aihuiji.meeting.ui.components.ToolAction
import com.aihuiji.meeting.ui.home.RecoveryBanner
import com.aihuiji.meeting.ui.home.SelfCheckOverlay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aihuiji.meeting.R
import com.aihuiji.meeting.container
import com.aihuiji.meeting.ui.components.IconCircleButton
import com.aihuiji.meeting.ui.components.SubpageHost
import com.aihuiji.meeting.ui.home.MeetingCard
import com.aihuiji.meeting.ui.theme.Palette
import com.aihuiji.meeting.ui.theme.Type

/** S11 history grid (cross-meeting search arrives in M2). */
@Composable
fun HistoryScreen(onOpen: (String) -> Unit, onSettings: () -> Unit, onBack: () -> Unit) {
    val container = LocalContext.current.container
    val meetings by container.repository.meetings.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    var selfCheck by remember { mutableStateOf(false) }
    var dismissedRecovery by remember { mutableStateOf(false) }
    val unfinished = remember(meetings) { container.repository.unfinished(container.meetingController.live.value?.record?.id) }
    Box(Modifier.fillMaxSize()) {
        SubpageHost(contentPadding = 24.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconCircleButton(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back), onBack, size = 72.dp)
                Spacer(Modifier.width(20.dp))
                Column {
                    Text(stringResource(R.string.history_title), style = Type.TitleL)
                    Text(stringResource(R.string.history_retention, settings.retentionDays, settings.localCacheLimit), style = Type.Caption, color = Palette.Text2.copy(alpha = 0.8f))
                }
                Spacer(Modifier.weight(1f))
                ToolAction(Icons.Outlined.FactCheck, stringResource(R.string.action_self_check), { selfCheck = true })
                Spacer(Modifier.width(16.dp))
                ToolAction(Icons.Outlined.Settings, stringResource(R.string.action_settings), onSettings)
            }
            if (unfinished.isNotEmpty() && !dismissedRecovery) {
                Spacer(Modifier.height(16.dp))
                RecoveryBanner(unfinished.first(), onRecover = {
                    container.meetingController.recover(it.id)
                    onOpen(it.id)
                }, onDismiss = { dismissedRecovery = true })
            }
            Spacer(Modifier.height(20.dp))
            if (meetings.isEmpty()) {
                Column(Modifier.weight(1f).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(
                        Modifier.size(100.dp).clip(CircleShape).background(Palette.Brand500.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Outlined.Mic, null, tint = Palette.Brand400, modifier = Modifier.size(48.dp)) }
                    Spacer(Modifier.height(20.dp))
                    Text(stringResource(R.string.recent_empty), style = Type.TitleM)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.history_empty_hint), style = Type.Caption)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    items(meetings, key = { it.id }) { m -> MeetingCard(m) { onOpen(m.id) } }
                }
            }
        }
        if (selfCheck) {
            SelfCheckOverlay(mode = MeetingMode.VIDEO, standalone = true, onProceed = { selfCheck = false }, onCancel = { selfCheck = false })
        }
    }
}
