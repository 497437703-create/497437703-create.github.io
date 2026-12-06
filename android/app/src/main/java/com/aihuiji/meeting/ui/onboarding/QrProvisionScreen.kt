package com.aihuiji.meeting.ui.onboarding

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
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
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aihuiji.meeting.R
import com.aihuiji.meeting.container
import com.aihuiji.meeting.core.provider.HealthResult
import com.aihuiji.meeting.data.DeviceRedeemClient
import com.aihuiji.meeting.data.ProvisionSource
import com.aihuiji.meeting.data.RedeemResult
import com.aihuiji.meeting.ui.components.IconCircleButton
import com.aihuiji.meeting.ui.components.PrimaryButton
import com.aihuiji.meeting.ui.components.SecondaryButton
import com.aihuiji.meeting.ui.components.SubpageHost
import com.aihuiji.meeting.ui.components.glass
import com.aihuiji.meeting.ui.labels.ProviderErrorText
import com.aihuiji.meeting.ui.theme.Palette
import com.aihuiji.meeting.ui.theme.Type
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * End-user onboarding: **扫码接入** → redeem → TokenVault + Server Profile → health.
 * Short access Key is not offered here (IT Advanced only).
 */
@Composable
fun QrProvisionScreen(onBack: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val container = ctx.container
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var cameraOn by remember { mutableStateOf(true) }
    var hasCamPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCamPermission = granted
        if (!granted) status = ctx.getString(R.string.provision_camera_denied)
    }

    fun runRedeem(raw: String, source: ProvisionSource) {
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
                    cameraOn = true
                }
                is RedeemResult.Ok -> {
                    val outcome = container.profileImporter.apply(result.response, result.adminBaseUrl, source)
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
                    if (health is HealthResult.Ok || outcome.ready || settings.provisioned || container.settings.value.provisioned) {
                        onDone()
                    } else {
                        cameraOn = true
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCamPermission) askCamera.launch(Manifest.permission.CAMERA)
    }

    SubpageHost(contentPadding = 24.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconCircleButton(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back), onBack, size = 72.dp)
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.provision_title), style = Type.TitleL)
                Text(stringResource(R.string.provision_sub), style = Type.Caption, color = Palette.Text2)
            }
            Icon(Icons.Outlined.QrCodeScanner, null, tint = Palette.Brand400, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Box(
                Modifier
                    .weight(1.2f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(28.dp))
                    .background(Palette.Bg1)
                    .border(1.dp, Palette.Stroke, RoundedCornerShape(28.dp)),
            ) {
                if (hasCamPermission && cameraOn && !busy) {
                    QrCameraPreview(
                        onQr = { raw -> runRedeem(raw, ProvisionSource.QR) },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Column(
                        Modifier.fillMaxSize().padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            when {
                                busy -> stringResource(R.string.provision_redeeming)
                                !hasCamPermission -> stringResource(R.string.provision_camera_needed)
                                else -> stringResource(R.string.provision_camera_paused)
                            },
                            style = Type.Body,
                            color = Palette.Text2,
                        )
                        if (!hasCamPermission) {
                            Spacer(Modifier.height(16.dp))
                            SecondaryButton(stringResource(R.string.provision_grant_camera), {
                                askCamera.launch(Manifest.permission.CAMERA)
                            }, height = 64.dp)
                        }
                    }
                }
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(220.dp)
                        .border(3.dp, Palette.Brand400.copy(alpha = 0.85f), RoundedCornerShape(24.dp)),
                )
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.provision_hint), style = Type.Body, color = Palette.Text2)
                status?.let {
                    Text(
                        it,
                        style = Type.Caption,
                        color = if (it.contains("已连接") || it.startsWith("已")) Palette.Success else Palette.Warning,
                    )
                }
                if (settings.adminBaseUrl.isNotBlank()) {
                    Text(
                        stringResource(R.string.provision_admin_bound, settings.adminBaseUrl),
                        style = Type.Caption,
                        color = Palette.Text2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.weight(1f))
                PrimaryButton(
                    stringResource(R.string.provision_scan_again),
                    {
                        status = null
                        cameraOn = true
                        if (!hasCamPermission) askCamera.launch(Manifest.permission.CAMERA)
                    },
                    height = 64.dp,
                    enabled = !busy,
                )
                SecondaryButton(stringResource(R.string.action_back), onBack, height = 64.dp, enabled = !busy)
            }
        }
    }
}

@Composable
private fun QrCameraPreview(onQr: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val handled = remember { AtomicBoolean(false) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PreviewView(ctx).also { view ->
                view.scaleType = PreviewView.ScaleType.FILL_CENTER
                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener(
                    {
                        val provider = providerFuture.get()
                        val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .setResolutionSelector(
                                ResolutionSelector.Builder()
                                    .setResolutionStrategy(
                                        ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
                                    )
                                    .build(),
                            )
                            .build()
                        val reader = MultiFormatReader()
                        analysis.setAnalyzer(analysisExecutor) { image ->
                            if (handled.get()) {
                                image.close()
                                return@setAnalyzer
                            }
                            val nv21 = image.toNv21()
                            val source = PlanarYUVLuminanceSource(
                                nv21, image.width, image.height, 0, 0, image.width, image.height, false,
                            )
                            val text = runCatching {
                                reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
                            }.getOrNull()
                            reader.reset()
                            image.close()
                            if (!text.isNullOrBlank() && handled.compareAndSet(false, true)) {
                                view.post { onQr(text) }
                            }
                        }
                        runCatching {
                            provider.unbindAll()
                            provider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                analysis,
                            )
                        }.recoverCatching {
                            provider.unbindAll()
                            provider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_FRONT_CAMERA,
                                preview,
                                analysis,
                            )
                        }
                    },
                    ContextCompat.getMainExecutor(ctx),
                )
            }
        },
    )
}

/** YUV_420_888 → NV21 for ZXing. */
private fun androidx.camera.core.ImageProxy.toNv21(): ByteArray {
    val yBuffer = planes[0].buffer
    val uBuffer = planes[1].buffer
    val vBuffer = planes[2].buffer
    val ySize = yBuffer.remaining()
    val uSize = uBuffer.remaining()
    val vSize = vBuffer.remaining()
    val nv21 = ByteArray(ySize + uSize + vSize)
    yBuffer.get(nv21, 0, ySize)
    vBuffer.get(nv21, ySize, vSize)
    uBuffer.get(nv21, ySize + vSize, uSize)
    return nv21
}

/** Compact paste field used only from Settings › 高级 (IT). */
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
