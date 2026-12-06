package com.aihuiji.meeting.ui.onboarding

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aihuiji.meeting.R
import com.aihuiji.meeting.container
import com.aihuiji.meeting.core.provider.HealthResult
import com.aihuiji.meeting.data.DeviceRedeemClient
import com.aihuiji.meeting.data.PairPollResult
import com.aihuiji.meeting.data.PairSessionResult
import com.aihuiji.meeting.data.ProvisionSource
import com.aihuiji.meeting.data.RedeemResult
import com.aihuiji.meeting.share.QrImage
import com.aihuiji.meeting.ui.components.IconCircleButton
import com.aihuiji.meeting.ui.components.PrimaryButton
import com.aihuiji.meeting.ui.components.SecondaryButton
import com.aihuiji.meeting.ui.components.SubpageHost
import com.aihuiji.meeting.ui.components.glass
import com.aihuiji.meeting.ui.labels.ProviderErrorText
import com.aihuiji.meeting.ui.theme.Palette
import com.aihuiji.meeting.ui.theme.Type
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * End-user onboarding: **APK shows QR** → phone scans → admin confirms → device polls → TokenVault.
 * Camera scan of admin QR is IT-only fallback (demoted). Short Key is Advanced-only.
 */
@Composable
fun QrProvisionScreen(onBack: () -> Unit, onDone: () -> Unit) {
    var mode by remember { mutableStateOf(ProvisionUiMode.ShowQr) }
    when (mode) {
        ProvisionUiMode.ShowQr -> ShowPairQrPane(
            onBack = onBack,
            onDone = onDone,
            onItCamera = { mode = ProvisionUiMode.ItCamera },
        )
        ProvisionUiMode.ItCamera -> ItCameraRedeemPane(
            onBack = { mode = ProvisionUiMode.ShowQr },
            onDone = onDone,
        )
    }
}

private enum class ProvisionUiMode { ShowQr, ItCamera }

@Composable
private fun ShowPairQrPane(onBack: () -> Unit, onDone: () -> Unit, onItCamera: () -> Unit) {
    val ctx = LocalContext.current
    val container = ctx.container
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var adminDraft by remember(settings.adminBaseUrl) { mutableStateOf(settings.adminBaseUrl) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pairUrl by remember { mutableStateOf<String?>(null) }
    var sessionId by remember { mutableStateOf<String?>(null) }
    var pollEveryMs by remember { mutableStateOf(2_000L) }
    var boundAdmin by remember { mutableStateOf(settings.adminBaseUrl) }
    var sessionEpoch by remember { mutableIntStateOf(0) }

    fun startSession() {
        if (busy) return
        val base = adminDraft.trim().ifBlank { settings.adminBaseUrl.trim() }
        if (base.isBlank()) {
            status = ctx.getString(R.string.provision_need_admin_base)
            return
        }
        container.settings.update { it.copy(adminBaseUrl = DeviceRedeemClient.normalizeBase(base) ?: base.trim()) }
        busy = true
        status = ctx.getString(R.string.provision_creating_session)
        pairUrl = null
        sessionId = null
        scope.launch {
            when (val result = container.pairClient.createSession(base, container.deviceId())) {
                is PairSessionResult.Failed -> {
                    status = result.message
                    busy = false
                }
                is PairSessionResult.Ok -> {
                    boundAdmin = result.adminBaseUrl
                    container.settings.update { it.copy(adminBaseUrl = result.adminBaseUrl) }
                    adminDraft = result.adminBaseUrl
                    pairUrl = result.pairUrl
                    sessionId = result.sessionId
                    pollEveryMs = result.pollIntervalMs
                    status = ctx.getString(R.string.provision_waiting_phone)
                    busy = false
                    sessionEpoch++
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (settings.adminBaseUrl.isNotBlank()) startSession()
    }

    LaunchedEffect(sessionId, sessionEpoch) {
        val sid = sessionId ?: return@LaunchedEffect
        val admin = boundAdmin
        while (isActive) {
            delay(pollEveryMs)
            when (val poll = container.pairClient.poll(admin, sid, container.deviceId())) {
                is PairPollResult.Waiting -> {
                    status = ctx.getString(R.string.provision_waiting_phone)
                }
                is PairPollResult.Failed -> {
                    status = poll.message
                    if (poll.code == "expired" || poll.code == "revoked") {
                        pairUrl = null
                        sessionId = null
                    }
                    break
                }
                is PairPollResult.Ready -> {
                    busy = true
                    status = ctx.getString(R.string.provision_applying)
                    val outcome = container.profileImporter.apply(
                        poll.response,
                        poll.adminBaseUrl,
                        ProvisionSource.PHONE_PAIR,
                    )
                    val profile = container.settings.value.profiles.first { it.id == outcome.profileId }
                    val health = container.providers.open(profile).health()
                    status = when (health) {
                        is HealthResult.Ok -> ctx.getString(
                            R.string.provision_ok_connected,
                            profile.resolvedDisplayName(),
                        )
                        is HealthResult.Unavailable -> ctx.getString(
                            R.string.provision_ok_health_fail,
                            profile.resolvedDisplayName(),
                            health.error?.let { ProviderErrorText.describe(ctx, it) } ?: health.reason,
                        )
                        HealthResult.NotConfigured -> ctx.getString(
                            R.string.provision_ok_vault_empty,
                            profile.resolvedDisplayName(),
                        )
                    }
                    busy = false
                    if (health is HealthResult.Ok || outcome.ready || container.settings.value.provisioned) {
                        onDone()
                    }
                    break
                }
            }
        }
    }

    SubpageHost(contentPadding = 24.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconCircleButton(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back), onBack, size = 72.dp)
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.provision_title), style = Type.TitleL)
                Text(stringResource(R.string.provision_sub), style = Type.Caption, color = Palette.Text2)
            }
            Icon(Icons.Outlined.QrCode2, null, tint = Palette.Brand400, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Box(
                Modifier
                    .weight(1.15f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(28.dp))
                    .background(Palette.Bg1)
                    .border(1.dp, Palette.Stroke, RoundedCornerShape(28.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val url = pairUrl
                if (url != null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        QrImage(
                            content = url,
                            modifier = Modifier
                                .size(280.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Palette.Text1)
                                .padding(12.dp),
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            stringResource(R.string.provision_show_qr_hint),
                            style = Type.Caption,
                            color = Palette.Text2,
                        )
                    }
                } else {
                    Text(
                        status ?: stringResource(R.string.provision_need_admin_base),
                        style = Type.Body,
                        color = Palette.Warning,
                        modifier = Modifier.padding(32.dp),
                    )
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(stringResource(R.string.provision_hint), style = Type.Body, color = Palette.Text2)
                RedeemPasteField(
                    value = adminDraft,
                    onChange = { adminDraft = it },
                    hint = stringResource(R.string.field_admin_base_hint),
                )
                status?.let {
                    Text(
                        it,
                        style = Type.Caption,
                        color = if (it.contains("已连接") || it.startsWith("已")) Palette.Success else Palette.Warning,
                    )
                }
                if (boundAdmin.isNotBlank()) {
                    Text(
                        stringResource(R.string.provision_admin_bound, boundAdmin),
                        style = Type.Caption,
                        color = Palette.Text2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.weight(1f))
                PrimaryButton(
                    stringResource(R.string.provision_refresh_qr),
                    { startSession() },
                    height = 64.dp,
                    enabled = !busy,
                )
                SecondaryButton(stringResource(R.string.action_back), onBack, height = 64.dp, enabled = !busy)
                SecondaryButton(
                    stringResource(R.string.provision_it_camera),
                    onItCamera,
                    height = 56.dp,
                    enabled = !busy,
                )
            }
        }
    }
}

/** IT-only: APK camera scans an admin redeem QR (demoted; not the main CTA). */
@Composable
private fun ItCameraRedeemPane(onBack: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val container = ctx.container
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var cameraOn by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var cameraRetry by remember { mutableIntStateOf(0) }
    var hasCamPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCamPermission = granted
        if (granted) {
            cameraError = null
            cameraOn = true
            cameraRetry++
        } else {
            cameraOn = false
            status = ctx.getString(R.string.provision_camera_denied)
            cameraError = ctx.getString(R.string.provision_camera_denied)
        }
    }

    fun ensureCamera() {
        val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        hasCamPermission = granted
        if (granted) {
            cameraError = null
            cameraOn = true
            cameraRetry++
        } else {
            cameraOn = false
            askCamera.launch(Manifest.permission.CAMERA)
        }
    }

    fun runRedeem(raw: String) {
        if (busy) return
        val parsed = DeviceRedeemClient.parseQrPayload(raw)
        if (parsed == null) {
            status = ctx.getString(R.string.provision_qr_invalid)
            return
        }
        val base = parsed.adminBaseUrl.ifBlank { settings.adminBaseUrl.trim() }
        if (base.isBlank()) {
            status = ctx.getString(R.string.provision_need_admin_base)
            return
        }
        busy = true
        status = ctx.getString(R.string.provision_redeeming)
        cameraOn = false
        scope.launch {
            when (val result = container.redeemClient.redeem(base, parsed.ticket, container.deviceId())) {
                is RedeemResult.Failed -> {
                    status = result.message
                    busy = false
                    ensureCamera()
                }
                is RedeemResult.Ok -> {
                    val outcome = container.profileImporter.apply(result.response, result.adminBaseUrl, ProvisionSource.QR)
                    val profile = container.settings.value.profiles.first { it.id == outcome.profileId }
                    val health = container.providers.open(profile).health()
                    status = when (health) {
                        is HealthResult.Ok -> ctx.getString(R.string.provision_ok_connected, profile.resolvedDisplayName())
                        is HealthResult.Unavailable -> ctx.getString(
                            R.string.provision_ok_health_fail,
                            profile.resolvedDisplayName(),
                            health.error?.let { ProviderErrorText.describe(ctx, it) } ?: health.reason,
                        )
                        HealthResult.NotConfigured -> ctx.getString(
                            R.string.provision_ok_vault_empty,
                            profile.resolvedDisplayName(),
                        )
                    }
                    busy = false
                    if (health is HealthResult.Ok || outcome.ready || container.settings.value.provisioned) {
                        onDone()
                    } else {
                        ensureCamera()
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) { ensureCamera() }

    SubpageHost(contentPadding = 24.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconCircleButton(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back), onBack, size = 72.dp)
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.provision_it_camera_title), style = Type.TitleL)
                Text(stringResource(R.string.provision_it_camera_sub), style = Type.Caption, color = Palette.Text2)
            }
        }
        Spacer(Modifier.height(16.dp))
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Palette.Bg1)
                .border(1.dp, Palette.Stroke, RoundedCornerShape(28.dp)),
        ) {
            when {
                hasCamPermission && cameraOn && !busy && cameraError == null -> {
                    key(cameraRetry) {
                        QrCameraPreview(
                            onQr = { runRedeem(it) },
                            onError = { msg ->
                                cameraError = msg
                                cameraOn = false
                                status = msg
                            },
                            onBound = { cameraError = null },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                else -> {
                    Column(
                        Modifier.fillMaxSize().padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            when {
                                busy -> stringResource(R.string.provision_redeeming)
                                cameraError != null -> cameraError!!
                                !hasCamPermission -> stringResource(R.string.provision_camera_needed)
                                else -> stringResource(R.string.provision_camera_paused)
                            },
                            style = Type.Body,
                            color = Palette.Warning,
                        )
                        Spacer(Modifier.height(16.dp))
                        SecondaryButton(
                            if (!hasCamPermission) stringResource(R.string.provision_grant_camera)
                            else stringResource(R.string.provision_retry_camera),
                            { ensureCamera() },
                            height = 64.dp,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        status?.let { Text(it, style = Type.Caption, color = Palette.Warning) }
        SecondaryButton(stringResource(R.string.provision_back_to_show_qr), onBack, height = 56.dp)
    }
}

@Composable
private fun QrCameraPreview(
    onQr: (String) -> Unit,
    onError: (String) -> Unit,
    onBound: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val handled = remember { AtomicBoolean(false) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val mainExecutor = remember { ContextCompat.getMainExecutor(context) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }

    DisposableEffect(lifecycleOwner, previewView) {
        val view = previewView
        if (view == null) {
            onDispose { }
        } else {
            var provider: ProcessCameraProvider? = null
            val bindRunnable = Runnable {
                ProcessCameraProvider.getInstance(context).addListener(
                    {
                        runCatching {
                            val p = ProcessCameraProvider.getInstance(context).get()
                            provider = p
                            bindCameraUseCases(
                                provider = p,
                                lifecycleOwner = lifecycleOwner,
                                previewView = view,
                                analysisExecutor = analysisExecutor,
                                handled = handled,
                                onQr = onQr,
                                onBound = onBound,
                                onError = onError,
                            )
                        }.onFailure { e ->
                            onError(context.getString(R.string.provision_camera_bind_fail, e.message ?: e.javaClass.simpleName))
                        }
                    },
                    mainExecutor,
                )
            }
            view.post(bindRunnable)
            onDispose {
                view.removeCallbacks(bindRunnable)
                runCatching { provider?.unbindAll() }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PreviewView(ctx).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                previewView = this
            }
        },
        update = { view ->
            if (previewView !== view) previewView = view
        },
    )
}

private fun bindCameraUseCases(
    provider: ProcessCameraProvider,
    lifecycleOwner: LifecycleOwner,
    previewView: PreviewView,
    analysisExecutor: ExecutorService,
    handled: AtomicBoolean,
    onQr: (String) -> Unit,
    onBound: () -> Unit,
    onError: (String) -> Unit,
) {
    val preview = Preview.Builder()
        .build()
        .also { it.surfaceProvider = previewView.surfaceProvider }

    val analysis = ImageAnalysis.Builder()
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
        .setResolutionSelector(
            ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
                )
                .build(),
        )
        .build()

    val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
            ),
        )
    }
    analysis.setAnalyzer(analysisExecutor) { image ->
        if (handled.get()) {
            image.close()
            return@setAnalyzer
        }
        val text = runCatching {
            val nv21 = image.toNv21()
            val source = PlanarYUVLuminanceSource(
                nv21, image.width, image.height, 0, 0, image.width, image.height, false,
            )
            reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
        }.getOrNull()
        reader.reset()
        image.close()
        if (!text.isNullOrBlank() && handled.compareAndSet(false, true)) {
            previewView.post { onQr(text) }
        }
    }

    provider.unbindAll()
    val selectors = cameraSelectorsInPriority(provider)
    if (selectors.isEmpty()) {
        onError(previewView.context.getString(R.string.provision_camera_none))
        return
    }
    var lastError: Throwable? = null
    for (selector in selectors) {
        val ok = runCatching {
            provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
        }
        if (ok.isSuccess) {
            onBound()
            return
        }
        lastError = ok.exceptionOrNull()
        runCatching { provider.unbindAll() }
    }
    onError(
        previewView.context.getString(
            R.string.provision_camera_bind_fail,
            lastError?.message ?: "no_camera",
        ),
    )
}

private fun cameraSelectorsInPriority(provider: ProcessCameraProvider): List<CameraSelector> {
    val ordered = mutableListOf<CameraSelector>()
    fun addIfPresent(selector: CameraSelector) {
        if (runCatching { provider.hasCamera(selector) }.getOrDefault(false) && selector !in ordered) {
            ordered += selector
        }
    }
    addIfPresent(CameraSelector.DEFAULT_BACK_CAMERA)
    addIfPresent(CameraSelector.DEFAULT_FRONT_CAMERA)
    addIfPresent(CameraSelector.Builder().requireLensFacing(CameraSelector.LENS_FACING_EXTERNAL).build())
    for (info in provider.availableCameraInfos) {
        addIfPresent(info.cameraSelector)
    }
    return ordered
}

private fun androidx.camera.core.ImageProxy.toNv21(): ByteArray {
    val yPlane = planes[0]
    val uPlane = planes[1]
    val vPlane = planes[2]
    val yBuffer = yPlane.buffer
    val uBuffer = uPlane.buffer
    val vBuffer = vPlane.buffer
    val width = width
    val height = height
    val nv21 = ByteArray(width * height + width * height / 2)
    var out = 0
    val yRowStride = yPlane.rowStride
    val yPixelStride = yPlane.pixelStride
    if (yRowStride == width && yPixelStride == 1) {
        yBuffer.get(nv21, 0, width * height)
        out = width * height
    } else {
        for (row in 0 until height) {
            var col = 0
            while (col < width) {
                nv21[out++] = yBuffer.get(row * yRowStride + col * yPixelStride)
                col++
            }
        }
    }
    val chromaHeight = height / 2
    val chromaWidth = width / 2
    val vRowStride = vPlane.rowStride
    val uRowStride = uPlane.rowStride
    val vPixelStride = vPlane.pixelStride
    val uPixelStride = uPlane.pixelStride
    for (row in 0 until chromaHeight) {
        for (col in 0 until chromaWidth) {
            val vIndex = row * vRowStride + col * vPixelStride
            val uIndex = row * uRowStride + col * uPixelStride
            nv21[out++] = vBuffer.get(vIndex)
            nv21[out++] = uBuffer.get(uIndex)
        }
    }
    return nv21
}

/** Compact paste field used from Settings › 高级 (IT) and admin-base on show-QR. */
@Composable
fun RedeemPasteField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(72.dp)
            .glass(16.dp)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = Type.Label.copy(color = Palette.Text1),
            cursorBrush = SolidColor(Palette.Brand400),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(hint, style = Type.Label, color = Palette.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                inner()
            },
        )
    }
}
