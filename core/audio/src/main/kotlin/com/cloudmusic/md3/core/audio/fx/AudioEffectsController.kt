package com.cloudmusic.md3.core.audio.fx

import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Virtualizer
import androidx.media3.common.C
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.AudioEffectConfig
import com.cloudmusic.md3.core.model.EqPreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Click/pop-free native Android 10-band EQ & audio effects controller.
 * Keeps DynamicsProcessing continuously active once attached and smoothly ramps band gains
 * between flat (0 dB) and target values to eliminate audible DSP toggle pops.
 */
@Singleton
class AudioEffectsController @Inject constructor() {
    private val log = CloudLogger.tagged("core:audio:fx")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var boundSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var lastConfig: AudioEffectConfig = AudioEffectConfig()
    private var currentAppliedGains: FloatArray = FloatArray(10) { 0f }
    private var rampJob: Job? = null

    @Synchronized
    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId == 0) return
        if (audioSessionId == boundSessionId && dynamicsProcessing != null) return

        releaseInternal()
        boundSessionId = audioSessionId

        runCatching {
            val bandCount = EqPreset.BAND_FREQUENCIES_HZ.size
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,
                false,
                0,
                false,
                0,
                true,
                bandCount,
                true
            ).build()

            val dp = DynamicsProcessing(0, audioSessionId, config)
            val eq = DynamicsProcessing.Eq(true, true, bandCount)
            EqPreset.BAND_FREQUENCIES_HZ.forEachIndexed { idx, freqHz ->
                eq.setBand(idx, DynamicsProcessing.EqBand(true, freqHz.toFloat(), 0f))
            }
            dp.setPostEqAllChannelsTo(eq)
            // Keep DSP enabled permanently at 0dB to avoid enable/disable PCM discontinuity pops
            dp.enabled = true
            dynamicsProcessing = dp
            currentAppliedGains = FloatArray(bandCount) { 0f }
            log.i("10-band EQ attached pop-free to session=$audioSessionId")
        }.onFailure {
            log.w("DynamicsProcessing unavailable: ${it.message}")
        }

        runCatching {
            bassBoost = BassBoost(0, audioSessionId).apply { enabled = true; if (strengthSupported) setStrength(0) }
        }
        runCatching {
            virtualizer = Virtualizer(0, audioSessionId).apply { enabled = true; if (strengthSupported) setStrength(0) }
        }

        applyConfig(lastConfig)
    }

    fun applyConfig(config: AudioEffectConfig) {
        lastConfig = config
        val targetGains = FloatArray(10) { idx ->
            if (config.enabled) config.bandGainsDb.getOrElse(idx) { 0f }.coerceIn(-12f, 12f) else 0f
        }
        val targetBass = if (config.enabled) (config.bassBoostLevel.coerceIn(0f, 1f) * 1000f).toInt() else 0
        val targetVirt = if (config.enabled) (config.virtualizerLevel.coerceIn(0f, 1f) * 1000f).toInt() else 0

        rampJob?.cancel()
        rampJob = scope.launch {
            val startGains = currentAppliedGains.copyOf()
            val steps = 8
            for (step in 1..steps) {
                val t = step.toFloat() / steps.toFloat()
                val interpolated = FloatArray(10) { i ->
                    startGains[i] + (targetGains[i] - startGains[i]) * t
                }
                writeGainsToDsp(interpolated)
                currentAppliedGains = interpolated
                if (step < steps) delay(15L)
            }
            writeBassAndVirt(targetBass.toShort(), targetVirt.toShort())
        }
    }

    @Synchronized
    private fun writeGainsToDsp(gains: FloatArray) {
        dynamicsProcessing?.let { dp ->
            runCatching {
                val eq = DynamicsProcessing.Eq(true, true, EqPreset.BAND_FREQUENCIES_HZ.size)
                EqPreset.BAND_FREQUENCIES_HZ.forEachIndexed { idx, freqHz ->
                    eq.setBand(idx, DynamicsProcessing.EqBand(true, freqHz.toFloat(), gains[idx]))
                }
                dp.setPostEqAllChannelsTo(eq)
            }
        }
    }

    @Synchronized
    private fun writeBassAndVirt(bassStrength: Short, virtStrength: Short) {
        bassBoost?.let { bb ->
            runCatching { if (bb.strengthSupported) bb.setStrength(bassStrength) }
        }
        virtualizer?.let { virt ->
            runCatching { if (virt.strengthSupported) virt.setStrength(virtStrength) }
        }
    }

    @Synchronized
    fun release() {
        rampJob?.cancel()
        releaseInternal()
        boundSessionId = C.AUDIO_SESSION_ID_UNSET
    }

    private fun releaseInternal() {
        runCatching { dynamicsProcessing?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        dynamicsProcessing = null
        bassBoost = null
        virtualizer = null
    }
}
