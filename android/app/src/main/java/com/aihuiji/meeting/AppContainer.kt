package com.aihuiji.meeting

import android.app.Application
import android.content.Context
import com.aihuiji.meeting.core.provider.ProviderFactory
import com.aihuiji.meeting.data.DevicePairClient
import com.aihuiji.meeting.data.DeviceRedeemClient
import com.aihuiji.meeting.data.MeetingRepository
import com.aihuiji.meeting.data.PairAdminBaseSeeder
import com.aihuiji.meeting.data.ProfileImporter
import com.aihuiji.meeting.data.SettingsStore
import com.aihuiji.meeting.data.TencentHyCredentialSeeder
import com.aihuiji.meeting.data.TokenVault
import com.aihuiji.meeting.device.DeviceChecker
import com.aihuiji.meeting.export.Exporter
import com.aihuiji.meeting.integration.ZhiqingManagedStore
import com.aihuiji.meeting.meeting.MeetingController
import com.aihuiji.meeting.service.MeetingForegroundService
import com.aihuiji.meeting.update.HttpJsonUpdateSource
import com.aihuiji.meeting.update.UpdateCheckResult
import com.aihuiji.meeting.update.UpdateChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsStore(context)
    val tokens = TokenVault(context)
    val zhiqingManaged = ZhiqingManagedStore(context)
    val repository = MeetingRepository(File(context.filesDir, "meetings"))
    val providers = ProviderFactory(File(context.cacheDir, "spool").apply { mkdirs() }) { id, slot -> tokens.get(slot.key(id)) }
    val redeemClient = DeviceRedeemClient()
    val pairClient = DevicePairClient()
    val profileImporter = ProfileImporter(settings, tokens)
    val deviceChecker = DeviceChecker(context)
    val meetingController = MeetingController(context, settings, repository, providers)
    val exporter = Exporter(context)
    val updateChecker = UpdateChecker(context, HttpJsonUpdateSource(BuildConfig.UPDATE_MANIFEST_URL))
    private val appContext = context.applicationContext

    fun deviceId(): String =
        android.provider.Settings.Secure.getString(appContext.contentResolver, android.provider.Settings.Secure.ANDROID_ID)
            ?.takeIf { it.isNotBlank() }
            ?: "unknown-device"

    /** Auto OTA check once per process; failures stay quiet. */
    fun scheduleAutoUpdateCheck() {
        appScope.launch {
            delay(2_500)
            when (val result = updateChecker.check(respectSkip = true)) {
                is UpdateCheckResult.Available ->
                    appContext.startActivity(UpdateActivity.intent(appContext, result.manifest))
                else -> Unit
            }
        }
    }
}

class AiHuijiApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Optional BuildConfig seed → TokenVault (values never logged).
        TencentHyCredentialSeeder.apply(container.settings, container.tokens)
        // Default pairing admin HTTPS origin when prefs empty (not a secret; IT may override in 高级).
        PairAdminBaseSeeder.apply(container.settings)
        MeetingForegroundService.ensureChannel(this)
        container.appScope.launch {
            container.repository.load()
            val s = container.settings.value
            container.repository.prune(s.retentionDays, s.localCacheLimit)
        }
        container.scheduleAutoUpdateCheck()
    }
}

val Context.container: AppContainer get() = (applicationContext as AiHuijiApp).container
