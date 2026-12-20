package com.cloudmusic.md3.feature.search

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaRecorder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.sqrt

/** 原生音频采集与视频音轨解码工具（供网易云听歌识曲使用） */
internal object AudioRecognizeHelper {

    const val MIC_SAMPLE_RATE = 8000

    data class DecodedAudio(
        val monoPcm: FloatArray,
        val sampleRate: Int
    )

    /**
     * 使用系统 AudioRecord 以 8kHz 单声道录制指定时长（最长 15 秒），
     * 支持通过 shouldStopEarly 提前结束录音并保留已采集音频用于立即识别。
     */
    @SuppressLint("MissingPermission")
    suspend fun recordMicMono8k(
        durationSec: Int,
        shouldStopEarly: () -> Boolean = { false },
        onLevel: (Float) -> Unit,
        onProgressSec: (Int) -> Unit
    ): DecodedAudio = withContext(Dispatchers.IO) {
        val totalSamples = MIC_SAMPLE_RATE * durationSec
        val minBuf = AudioRecord.getMinBufferSize(
            MIC_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            MIC_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 2
        )
        check(recorder.state == AudioRecord.STATE_INITIALIZED) { "无法初始化麦克风，请检查录音权限" }

        val output = FloatArray(totalSamples)
        val chunk = ShortArray(800) // 100ms 块
        var written = 0
        var lastReportedSec = -1

        try {
            recorder.startRecording()
            while (written < totalSamples && currentCoroutineContext().isActive && !shouldStopEarly()) {
                val toRead = minOf(chunk.size, totalSamples - written)
                val read = recorder.read(chunk, 0, toRead)
                if (read > 0) {
                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val f = chunk[i] / 32768f
                        output[written + i] = f
                        sumSq += (f * f).toDouble()
                    }
                    written += read
                    val rms = sqrt(sumSq / read).toFloat()
                    onLevel((rms * 4.5f).coerceIn(0f, 1f))
                    val sec = (written / MIC_SAMPLE_RATE)
                    if (sec != lastReportedSec) {
                        lastReportedSec = sec
                        onProgressSec(sec)
                    }
                } else if (read < 0) {
                    break
                }
            }
        } finally {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }

        val finalPcm = if (written == totalSamples) output else output.copyOf(written)
        DecodedAudio(finalPcm, MIC_SAMPLE_RATE)
    }

    /**
     * 使用 Android 原生 MediaExtractor + MediaCodec 解码视频或音频文件中的音轨，
     * 提取第 0 声道 PCM（自动跳过开头 1 秒静音并最多截取 9 秒用于高效识曲）。
     */
    suspend fun extractMonoPcmFromMediaUri(
        context: Context,
        uri: Uri,
        maxCaptureSec: Int = 9
    ): DecodedAudio = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            val fmt = audioFormat ?: throw IllegalStateException("所选视频中未检测到音轨")
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: throw IllegalStateException("未知音频编码格式")
            var sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channelCount = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            val durationUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) {
                fmt.getLong(MediaFormat.KEY_DURATION)
            } else 0L

            extractor.selectTrack(audioTrackIndex)
            // 若视频超过 10 秒，跳过前 1.5 秒避开片头静音
            if (durationUs > 10_000_000L) {
                extractor.seekTo(1_500_000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }

            val codec = MediaCodec.createDecoderByType(mime)
            val maxSamples = sampleRate * maxCaptureSec
            val samples = FloatArray(maxSamples)
            var count = 0

            try {
                codec.configure(fmt, null, null, 0)
                codec.start()

                val bufferInfo = MediaCodec.BufferInfo()
                var sawInputEOS = false
                var sawOutputEOS = false

                while (!sawOutputEOS && count < maxSamples && currentCoroutineContext().isActive) {
                    if (!sawInputEOS) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sawInputEOS = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    when {
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size > 0) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                val totalShorts = shortBuf.remaining()
                                var i = 0
                                while (i < totalShorts && count < maxSamples) {
                                    // 仅取 Channel 0（与网易云官方插件一致）
                                    samples[count++] = shortBuf.get(i) / 32768f
                                    i += channelCount
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                sawOutputEOS = true
                            }
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val newFmt = codec.outputFormat
                            if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                sampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            }
                            if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                channelCount = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                            }
                        }
                    }
                }
            } finally {
                runCatching { codec.stop() }
                runCatching { codec.release() }
            }

            require(count >= sampleRate * 2) { "提取到的有效音轨不足 2 秒，无法识曲" }
            DecodedAudio(samples.copyOf(count), sampleRate)
        } finally {
            runCatching { extractor.release() }
        }
    }
}
