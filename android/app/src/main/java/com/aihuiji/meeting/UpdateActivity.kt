package com.aihuiji.meeting

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.aihuiji.meeting.ui.components.PrimaryButton
import com.aihuiji.meeting.ui.components.SecondaryButton
import com.aihuiji.meeting.ui.theme.AiHuijiTheme
import com.aihuiji.meeting.ui.theme.Palette
import com.aihuiji.meeting.ui.theme.Type
import com.aihuiji.meeting.update.ApkInstaller
import com.aihuiji.meeting.update.UpdateManifest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
/**
 * Prompt + download + system package installer. Never silent / force-installs —
 * user confirms here, then again in the system installer.
 */
class UpdateActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var installer: ApkInstaller
    private var manifest by mutableStateOf<UpdateManifest?>(null)
    private var downloading by mutableStateOf(false)
    private var progress by mutableFloatStateOf(0f)
    private var status by mutableStateOf<String?>(null)
    private var pendingInstallAfterPermission = false

    private val unknownSourcesLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (pendingInstallAfterPermission && installer.canRequestPackageInstalls()) {
                pendingInstallAfterPermission = false
                startDownloadAndInstall()
            } else if (pendingInstallAfterPermission) {
                pendingInstallAfterPermission = false
                status = getString(R.string.update_need_unknown_sources)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        installer = ApkInstaller(this)
        manifest = intent.getStringExtra(EXTRA_MANIFEST)?.let {
            runCatching { UpdateManifest.parse(it) }.getOrNull()
        }
        if (manifest == null) {
            finish()
            return
        }
        setContent {
            AiHuijiTheme {
                val m = manifest ?: return@AiHuijiTheme
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(Palette.Bg0)
                        .padding(48.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Text(stringResource(R.string.update_title), style = Type.TitleL)
                    Text(
                        stringResource(R.string.update_version_line, m.versionName, BuildConfig.VERSION_NAME),
                        style = Type.Body,
                    )
                    if (m.notes.isNotBlank()) {
                        Text(m.notes, style = Type.Caption, color = Palette.Text2)
                    }
                    status?.let { Text(it, style = Type.Caption, color = Palette.Warning) }
                    if (downloading) {
                        LinearProgressIndicator(
                            progress = { progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(12.dp),
                            color = Palette.Brand500,
                            trackColor = Palette.Bg2,
                        )
                        Text(stringResource(R.string.update_downloading), style = Type.Caption)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SecondaryButton(
                            stringResource(R.string.action_later),
                            onClick = {
                                container.updateChecker.skip(m.versionName)
                                finish()
                            },
                            enabled = !downloading,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(24.dp))
                        PrimaryButton(
                            stringResource(R.string.update_now),
                            onClick = ::onUpdateNow,
                            enabled = !downloading,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }

    private fun onUpdateNow() {
        if (!installer.canRequestPackageInstalls()) {
            pendingInstallAfterPermission = true
            status = getString(R.string.update_need_unknown_sources)
            unknownSourcesLauncher.launch(installer.unknownSourcesSettingsIntent())
            return
        }
        startDownloadAndInstall()
    }

    private fun startDownloadAndInstall() {
        val m = manifest ?: return
        downloading = true
        progress = 0f
        status = null
        scope.launch {
            try {
                val apk = withContext(Dispatchers.IO) {
                    installer.download(m) { read, total ->
                        if (total > 0) progress = read.toFloat() / total.toFloat()
                    }
                }
                startActivity(installer.installIntent(apk))
                finish()
            } catch (t: Throwable) {
                downloading = false
                status = getString(R.string.update_download_failed)
                Toast.makeText(this@UpdateActivity, R.string.update_download_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_MANIFEST = "manifest_json"

        fun intent(context: Context, manifest: UpdateManifest): Intent =
            Intent(context, UpdateActivity::class.java)
                .putExtra(EXTRA_MANIFEST, UpdateManifest.json.encodeToString(UpdateManifest.serializer(), manifest))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
