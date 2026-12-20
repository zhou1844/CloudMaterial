package com.cloudmusic.md3.core.ncm.api

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.zip.Deflater
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 网易云官方听歌识曲（shazam_v2 / hyai_1.2.0_client_1.0.0）纯 Kotlin 音频指纹生成器：
 * - 线性重采样至 8000 Hz 单声道并适配服务端合法时长桶（2/3/4/6/9/12/15s）
 * - 2048 点对称 Hamming 窗 + 2048 点 Radix-2 FFT 功率谱
 * - 999×T 对数幅值矩阵去均值 + 3×3 局部极大值 + 干扰过滤 + 竞争抑制
 * - Little-Endian 序列化 + Zlib 压缩 + AES-128-ECB 加密 + Base64 编码
 */
object NcmAudioFingerprinter {

    private const val TARGET_SAMPLE_RATE = 8000
    private const val FFT_SIZE = 2048
    private const val HOP_SIZE = 160
    private const val BIN_START = 25
    private const val BIN_END = 1023
    private const val NUM_BINS = BIN_END - BIN_START + 1 // 999
    private const val MIN_POWER_FLOOR = 1.119209287026024e-6f
    private const val VERSION_TAG = "hyai_1.2.0_client_1.0.0"
    private const val AES_KEY_ASCII = "4B97221F27F02907"

    private val VALID_BUCKETS = intArrayOf(2, 3, 4, 6, 9, 12, 15)

    private val hammingWindow: FloatArray by lazy {
        FloatArray(FFT_SIZE) { n ->
            (0.54 - 0.46 * cos(2.0 * PI * n / (FFT_SIZE - 1))).toFloat()
        }
    }

    private val cosTable: FloatArray by lazy {
        FloatArray(FFT_SIZE / 2) { k -> cos(-2.0 * PI * k / FFT_SIZE).toFloat() }
    }

    private val sinTable: FloatArray by lazy {
        FloatArray(FFT_SIZE / 2) { k -> sin(-2.0 * PI * k / FFT_SIZE).toFloat() }
    }

    data class FingerprintResult(
        val rawdata: String,
        val formDurationSec: Int,
        val peakCount: Int
    )

    private data class Peak(val bin: Int, val frame: Int, val level: Float)

    /** 从任意采样率单声道 PCM [-1f, 1f] 生成网易云官方识别指纹 */
    fun generateFingerprint(monoPcm: FloatArray, sampleRate: Int): FingerprintResult {
        require(monoPcm.isNotEmpty() && sampleRate > 0) { "音频数据为空" }

        // 1. 重采样至 8000 Hz
        val pcm8k = resampleTo8k(monoPcm, sampleRate)
        val rawSec = pcm8k.size.toFloat() / TARGET_SAMPLE_RATE
        require(rawSec >= 1.5f) { "音频时长不足 1.5 秒，无法生成有效指纹" }

        // 2. 适配网易云合法时长桶（2, 3, 4, 6, 9, 12, 15s，嵌入时长须在 ±1s 内）
        val (adaptedPcm, formDuration) = adaptToValidBucket(pcm8k)
        val embeddedDurationSec = adaptedPcm.size.toFloat() / TARGET_SAMPLE_RATE

        // 3. 分帧计算 2048 点 FFT 功率谱
        val numFrames = ((adaptedPcm.size - FFT_SIZE) / HOP_SIZE) + 1
        require(numFrames >= 3) { "有效音频帧不足，请录制更长片段" }

        // 转置为 [NUM_BINS][numFrames] 对数幅值矩阵
        val matrix = FloatArray(NUM_BINS * numFrames)
        val re = FloatArray(FFT_SIZE)
        val im = FloatArray(FFT_SIZE)
        val win = hammingWindow

        var sumDouble = 0.0
        for (f in 0 until numFrames) {
            val offset = f * HOP_SIZE
            for (n in 0 until FFT_SIZE) {
                re[n] = adaptedPcm[offset + n] * win[n]
                im[n] = 0f
            }
            fftRadix2(re, im)
            for (b in 0 until NUM_BINS) {
                val k = BIN_START + b
                val power = re[k] * re[k] + im[k] * im[k]
                val clamped = if (power > MIN_POWER_FLOOR) power else MIN_POWER_FLOOR
                val logVal = ln(sqrt(clamped.toDouble())).toFloat()
                matrix[b * numFrames + f] = logVal
                sumDouble += logVal.toDouble()
            }
        }

        // 4. 整矩阵去均值
        val mean = (sumDouble / matrix.size.toDouble()).toFloat()
        for (i in matrix.indices) {
            matrix[i] -= mean
        }

        // 5. 3×3 局部极大值扫描（命中峰值后时间轴步进 2 帧）
        val rawPeaks = ArrayList<Peak>(512)
        for (b in 1 until NUM_BINS - 1) {
            var f = 1
            while (f < numFrames - 1) {
                val v = matrix[b * numFrames + f]
                val isMax = v > matrix[(b - 1) * numFrames + (f - 1)] &&
                    v > matrix[(b - 1) * numFrames + f] &&
                    v > matrix[(b - 1) * numFrames + (f + 1)] &&
                    v > matrix[b * numFrames + (f - 1)] &&
                    v > matrix[b * numFrames + (f + 1)] &&
                    v > matrix[(b + 1) * numFrames + (f - 1)] &&
                    v > matrix[(b + 1) * numFrames + f] &&
                    v > matrix[(b + 1) * numFrames + (f + 1)]
                if (isMax) {
                    if (v > 0f) {
                        rawPeaks.add(Peak(b, f, v))
                    }
                    f += 2
                } else {
                    f += 1
                }
            }
        }

        // 6. 干扰过滤（±10 bin, ±5 frame 邻域均值）
        val filtered = ArrayList<Peak>(rawPeaks.size)
        for (p in rawPeaks) {
            val b0 = max(0, p.bin - 10)
            val b1 = min(NUM_BINS - 1, p.bin + 10)
            val f0 = max(0, p.frame - 5)
            val f1 = min(numFrames - 1, p.frame + 5)
            var sum = 0.0
            var cnt = 0
            for (bb in b0..b1) {
                val row = bb * numFrames
                for (ff in f0..f1) {
                    sum += matrix[row + ff]
                    cnt++
                }
            }
            val localMean = (sum / cnt.coerceAtLeast(1)).toFloat()
            if (localMean > 2f || (p.level - localMean) > 1f) {
                filtered.add(p)
            }
        }

        // 7. 竞争抑制（±30 bin, ±8 frame 邻域内若存在严格更大值则丢弃）
        val finalPeaks = ArrayList<Peak>(filtered.size)
        for (p in filtered) {
            val b0 = max(0, p.bin - 30)
            val b1 = min(NUM_BINS - 1, p.bin + 30)
            val f0 = max(0, p.frame - 8)
            val f1 = min(numFrames - 1, p.frame + 8)
            var suppressed = false
            outer@ for (bb in b0..b1) {
                val row = bb * numFrames
                for (ff in f0..f1) {
                    if (matrix[row + ff] > p.level) {
                        suppressed = true
                        break@outer
                    }
                }
            }
            if (!suppressed) {
                finalPeaks.add(Peak(p.bin + BIN_START, p.frame, p.level))
            }
        }

        finalPeaks.sortWith(compareBy<Peak> { it.frame }.thenBy { it.bin })

        // 8. Little-Endian 二进制序列化
        val versionBytes = VERSION_TAG.toByteArray(Charsets.US_ASCII) // 23 bytes
        val totalBytes = 4 + versionBytes.size + 4 + 4 + 4 + 5 + 4 + versionBytes.size + 4 + 4 + finalPeaks.size * 12
        val buf = ByteBuffer.allocate(totalBytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(versionBytes.size)
        buf.put(versionBytes)
        buf.putInt(0)
        buf.putFloat(0f)
        buf.putFloat(embeddedDurationSec)
        buf.put("FPVER".toByteArray(Charsets.US_ASCII))
        buf.putInt(versionBytes.size)
        buf.put(versionBytes)
        buf.put("Peak".toByteArray(Charsets.US_ASCII))
        buf.putInt(finalPeaks.size)
        for (p in finalPeaks) {
            buf.putInt(p.bin)
            buf.putInt(p.frame)
            buf.putFloat(p.level)
        }

        // 9. Zlib (level 6) + AES-128-ECB + Base64
        val compressed = zlibCompress(buf.array())
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(AES_KEY_ASCII.toByteArray(Charsets.US_ASCII), "AES"))
        val encrypted = cipher.doFinal(compressed)
        val base64 = Base64.getEncoder().encodeToString(encrypted)

        return FingerprintResult(
            rawdata = base64,
            formDurationSec = formDuration,
            peakCount = finalPeaks.size
        )
    }

    private fun resampleTo8k(input: FloatArray, srcRate: Int): FloatArray {
        if (srcRate == TARGET_SAMPLE_RATE) return input
        val ratio = srcRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
        val outLen = (input.size / ratio).toInt().coerceAtLeast(1)
        return FloatArray(outLen) { i ->
            val pos = i * ratio
            val idx = pos.toInt()
            val frac = (pos - idx).toFloat()
            val s0 = input[idx.coerceIn(0, input.lastIndex)]
            val s1 = input[(idx + 1).coerceIn(0, input.lastIndex)]
            s0 + (s1 - s0) * frac
        }
    }

    private fun adaptToValidBucket(pcm8k: FloatArray): Pair<FloatArray, Int> {
        val maxSamples = 16 * TARGET_SAMPLE_RATE
        val trimmed = if (pcm8k.size > maxSamples) pcm8k.copyOf(maxSamples) else pcm8k
        val sec = trimmed.size.toDouble() / TARGET_SAMPLE_RATE.toDouble()

        // 若已落入某个合法桶 ±1 秒内，优先选最接近的桶
        var bestBucket = -1
        var bestDiff = Double.MAX_VALUE
        for (b in VALID_BUCKETS) {
            val diff = abs(sec - b.toDouble())
            if (diff <= 1.0 && (diff < bestDiff || (abs(diff - bestDiff) < 1e-6 && b > bestBucket))) {
                bestDiff = diff
                bestBucket = b
            }
        }
        if (bestBucket > 0) {
            return trimmed to bestBucket
        }

        // 落在空隙（例如 7.5s / 10.5s / 13.5s）时向上静音补齐到下一个合法桶下界（b - 1 秒）
        val targetBucket = VALID_BUCKETS.firstOrNull { it > sec } ?: 15
        val targetSamples = ((targetBucket - 1).coerceAtLeast(2) * TARGET_SAMPLE_RATE)
        val padded = FloatArray(max(trimmed.size, targetSamples))
        trimmed.copyInto(padded)
        return padded to targetBucket
    }

    /** 原地 2048 点 Radix-2 Cooley-Tukey FFT */
    private fun fftRadix2(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val half = len shr 1
            val step = n / len
            var i = 0
            while (i < n) {
                var k = 0
                for (m in 0 until half) {
                    val wr = cosTable[k]
                    val wi = sinTable[k]
                    val uRe = re[i + m]
                    val uIm = im[i + m]
                    val vRe = re[i + m + half] * wr - im[i + m + half] * wi
                    val vIm = re[i + m + half] * wi + im[i + m + half] * wr
                    re[i + m] = uRe + vRe
                    im[i + m] = uIm + vIm
                    re[i + m + half] = uRe - vRe
                    im[i + m + half] = uIm - vIm
                    k += step
                }
                i += len
            }
            len = len shl 1
        }
    }

    private fun zlibCompress(data: ByteArray): ByteArray {
        val deflater = Deflater(6)
        deflater.setInput(data)
        deflater.finish()
        val out = ByteArrayOutputStream(data.size)
        val buf = ByteArray(4096)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            if (n > 0) out.write(buf, 0, n)
        }
        deflater.end()
        return out.toByteArray()
    }
}
