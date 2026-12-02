package com.aihuiji.meeting.core.provider

import com.aihuiji.meeting.core.model.Lang
import com.aihuiji.meeting.core.model.MeetingRecord
import com.aihuiji.meeting.core.model.ServerProfile
import com.aihuiji.meeting.core.model.ShareLink
import com.aihuiji.meeting.core.model.Summary

/**
 * Sole business entry for ASR / translation / minutes / health against the active [ServerProfile].
 * UI and meeting orchestration must not assemble URLs themselves — only talk to a [ModelGateway].
 */
interface ModelGateway {
    val profile: ServerProfile
    val location: ProviderLocation
    val backend: BackendKind

    suspend fun health(): HealthResult
    suspend fun openAsr(config: AsrSessionConfig): AsrSession
    suspend fun translate(text: String, from: Lang, to: Lang): String
    suspend fun summarize(request: MinutesRequest, onProgress: (Float) -> Unit): Summary
    suspend fun createShareLink(record: MeetingRecord): ShareLink

    val speaker: SpeakerProvider

    /** Underlying provider bundle (audio pipeline / meeting controller). Prefer the methods above for new code. */
    val bundle: ProviderBundle
}

/** Http-backed gateway: today wraps [ProviderFactory] / Hunyuan / demo implementations by profile. */
class HttpModelGateway(
    override val profile: ServerProfile,
    override val bundle: ProviderBundle,
) : ModelGateway {
    override val location: ProviderLocation get() = bundle.location
    override val backend: BackendKind get() = bundle.backend
    override val speaker: SpeakerProvider get() = bundle.speaker

    override suspend fun health(): HealthResult = bundle.gateway.health()

    override suspend fun openAsr(config: AsrSessionConfig): AsrSession = bundle.asr.open(config)

    override suspend fun translate(text: String, from: Lang, to: Lang): String =
        bundle.translation.translate(text, from, to)

    override suspend fun summarize(request: MinutesRequest, onProgress: (Float) -> Unit): Summary =
        bundle.minutes.generate(request, onProgress)

    override suspend fun createShareLink(record: MeetingRecord): ShareLink =
        bundle.minutes.createShareLink(record)
}
