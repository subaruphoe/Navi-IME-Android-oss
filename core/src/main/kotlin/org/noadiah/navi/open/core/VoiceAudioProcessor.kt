package org.noadiah.navi.open.core

import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * 鍵盤內語音輸入音訊處理管線：
 * 1. 對 `16 kHz` 單聲道 `Int16` PCM 分片以一階 IIR 分頻即時計算 60–120Hz 極光三頻段能量；
 * 2. 鬆手後執行去直流偏移與峰值增益正規化；
 * 3. 封裝 `16 kHz` 單聲道 `.wav` 或 `.m4a` Data URI，供本地 WebGPU/WASM 與千問雲端引擎共用。
 */
object VoiceAudioProcessor {

    data class MeterSnapshot(
        val level: Float = 0f,
        val low: Float = 0f,
        val mid: Float = 0f,
        val high: Float = 0f,
        val rawRMS: Float = 0f
    )

    data class NormalizedAudio(
        val samples16k: ShortArray,
        val durationSeconds: Double,
        val rawPeak: Int,
        val appliedGain: Float
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is NormalizedAudio) return false
            return samples16k.contentEquals(other.samples16k) &&
                durationSeconds == other.durationSeconds &&
                rawPeak == other.rawPeak &&
                appliedGain == other.appliedGain
        }

        override fun hashCode(): Int {
            var result = samples16k.contentHashCode()
            result = 31 * result + durationSeconds.hashCode()
            result = 31 * result + rawPeak
            result = 31 * result + appliedGain.hashCode()
            return result
        }
    }

    /** 直接從 `16 kHz` `ShortArray` PCM 分片計算三頻段視覺電平（供 Android 原生 `AudioRecord` 使用）。 */
    fun computeMeter(samples16k: ShortArray): MeterSnapshot {
        if (samples16k.isEmpty()) return MeterSnapshot()
        var sumSq = 0f
        var lowSq = 0f
        var midSq = 0f
        var highSq = 0f
        var lp1 = 0f
        var lp2 = 0f
        val inv32768 = 1f / 32768f

        for (raw in samples16k) {
            val x = raw.toFloat() * inv32768
            sumSq += x * x
            lp1 += 0.14f * (x - lp1)
            lp2 += 0.58f * (x - lp2)
            val bandLow = lp1
            val bandMid = lp2 - lp1
            val bandHigh = x - lp2
            lowSq += bandLow * bandLow
            midSq += bandMid * bandMid
            highSq += bandHigh * bandHigh
        }

        val n = max(samples16k.size, 1).toFloat()
        val rms = sqrt(sumSq / n)
        val lowRms = sqrt(lowSq / n)
        val midRms = sqrt(midSq / n)
        val highRms = sqrt(highSq / n)

        val gated = max(0f, rms - 0.00055f)
        val level = min(1f, (gated * 34f).pow(0.68f))
        val low = min(1f, max((max(0f, lowRms - 0.0004f) * 38f).pow(0.70f), level * 0.64f))
        val mid = min(1f, max((max(0f, midRms - 0.0003f) * 46f).pow(0.70f), level * 0.76f))
        val high = min(1f, max((max(0f, highRms - 0.0002f) * 56f).pow(0.70f), level * 0.54f))
        return MeterSnapshot(level = level, low = low, mid = mid, high = high, rawRMS = rms)
    }

    /** 解碼單一 Little-Endian Base64 `Int16` 音訊塊並同步計算三頻段視覺電平。 */
    fun decodeInt16ChunkAndMeter(base64: String): Pair<ShortArray, MeterSnapshot>? {
        val data = try {
            Base64.getDecoder().decode(base64)
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (data.size < 2) return null
        val sampleCount = data.size / 2
        val samples = ShortArray(sampleCount)
        for (i in 0 until sampleCount) {
            val lo = data[i * 2].toInt() and 0xFF
            val hi = data[i * 2 + 1].toInt()
            samples[i] = ((hi shl 8) or lo).toShort()
        }
        return samples to computeMeter(samples)
    }

    /** 去除直流偏置並將語音峰值正規化至 `-1.1 dBFS`（`~28,835`），上限放大 `28x`（`+28.9 dB`）並以軟飽和防爆音。 */
    fun normalizeGain(samples: ShortArray): NormalizedAudio {
        if (samples.isEmpty()) {
            return NormalizedAudio(ShortArray(0), 0.0, 0, 1.0f)
        }

        var sum = 0L
        for (s in samples) sum += s.toLong()
        val mean = sum.toFloat() / samples.size.toFloat()

        var rawPeak = 0f
        for (s in samples) {
            val centered = abs(s.toFloat() - mean)
            if (centered > rawPeak) rawPeak = centered
        }

        val rawPeakInt = rawPeak.roundToInt()
        val duration = samples.size.toDouble() / 16000.0
        if (rawPeak < 32f) {
            return NormalizedAudio(samples.copyOf(), duration, rawPeakInt, 1.0f)
        }

        val targetPeak = 28835.0f
        val gain = min(28.0f, max(1.0f, targetPeak / rawPeak))

        val out = ShortArray(samples.size)
        val softKnee = 29200.0f
        val ceiling = 32600.0f
        val kneeSpan = ceiling - softKnee

        for (i in samples.indices) {
            val amplified = (samples[i].toFloat() - mean) * gain
            val absVal = abs(amplified)
            val shaped = if (absVal <= softKnee) {
                amplified
            } else {
                val excess = (absVal - softKnee) / max(kneeSpan, 1f)
                val compressed = softKnee + kneeSpan * tanh(excess.toDouble()).toFloat()
                if (amplified >= 0f) compressed else -compressed
            }
            out[i] = min(32767.0f, max(-32768.0f, shaped)).roundToInt().toShort()
        }

        return NormalizedAudio(
            samples16k = out,
            durationSeconds = duration,
            rawPeak = rawPeakInt,
            appliedGain = gain
        )
    }

    /** 封裝 `16 kHz` 單聲道 `Int16` WAV 二進位。 */
    fun encodeWAV(samples16k: ShortArray): ByteArray {
        val dataBytes = samples16k.size * 2
        val out = ByteArrayOutputStream(44 + dataBytes)
        fun writeASCII(s: String) {
            out.write(s.toByteArray(Charsets.US_ASCII))
        }
        fun writeU32LE(v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
            out.write((v ushr 16) and 0xFF)
            out.write((v ushr 24) and 0xFF)
        }
        fun writeU16LE(v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
        }

        writeASCII("RIFF")
        writeU32LE(36 + dataBytes)
        writeASCII("WAVE")
        writeASCII("fmt ")
        writeU32LE(16)
        writeU16LE(1)
        writeU16LE(1)
        writeU32LE(16000)
        writeU32LE(32000)
        writeU16LE(2)
        writeU16LE(16)
        writeASCII("data")
        writeU32LE(dataBytes)

        for (s in samples16k) {
            val v = s.toInt()
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
        }
        return out.toByteArray()
    }

    /** 將 `Int16` 樣本編碼為 Little-Endian Base64。 */
    fun encodeNormalizedInt16Base64(samples16k: ShortArray): String {
        val bytes = ByteArray(samples16k.size * 2)
        for (i in samples16k.indices) {
            val v = samples16k[i].toInt()
            bytes[i * 2] = (v and 0xFF).toByte()
            bytes[i * 2 + 1] = ((v ushr 8) and 0xFF).toByte()
        }
        return Base64.getEncoder().encodeToString(bytes)
    }

    data class CloudAudioPayload(
        val dataURI: String,
        val byteCount: Int,
        val format: String
    )

    /** 產生發往千問雲端 API 之 `data:audio/mp4;base64,...`（或無 `.m4a` 時回退 `data:audio/wav;base64,...`）。 */
    fun makeCloudAudioDataURI(normalizedSamples16k: ShortArray, encodedM4A: ByteArray? = null): CloudAudioPayload {
        if (encodedM4A != null && encodedM4A.isNotEmpty()) {
            val b64 = Base64.getEncoder().encodeToString(encodedM4A)
            return CloudAudioPayload("data:audio/mp4;base64,$b64", encodedM4A.size, "m4a")
        }
        val wav = encodeWAV(normalizedSamples16k)
        val b64 = Base64.getEncoder().encodeToString(wav)
        return CloudAudioPayload("data:audio/wav;base64,$b64", wav.size, "wav")
    }

    /** 因果式即時串流語音增益正規化器（供 `qwen3-asr-flash-realtime` / `fun-asr-realtime` 邊講邊推流使用）。 */
    class StreamingGainNormalizer {
        private var dcEstimate = 0f
        private var runningPeak = 900f
        private var currentGain = 16f

        fun reset() {
            dcEstimate = 0f
            runningPeak = 900f
            currentGain = 16f
        }

        fun processChunk(input: ShortArray): ShortArray {
            if (input.isEmpty()) return ShortArray(0)
            var chunkPeak = 0f
            for (s in input) {
                val fs = s.toFloat()
                dcEstimate += 0.004f * (fs - dcEstimate)
                val centered = abs(fs - dcEstimate)
                if (centered > chunkPeak) chunkPeak = centered
            }

            if (chunkPeak >= 48f) {
                runningPeak = if (chunkPeak > runningPeak) {
                    runningPeak * 0.25f + chunkPeak * 0.75f
                } else {
                    max(chunkPeak, runningPeak * 0.965f)
                }
                val desiredGain = min(24.0f, max(1.0f, 22000.0f / max(runningPeak, 64.0f)))
                val alpha = if (desiredGain < currentGain) 0.55f else 0.18f
                currentGain += alpha * (desiredGain - currentGain)
            }

            val gain = currentGain
            val softKnee = 26000.0f
            val ceiling = 32500.0f
            val kneeSpan = ceiling - softKnee
            val out = ShortArray(input.size)
            for (i in input.indices) {
                val centered = input[i].toFloat() - dcEstimate
                val amp = centered * gain
                val a = abs(amp)
                val shaped = if (a <= softKnee) {
                    amp
                } else {
                    val excess = (a - softKnee) / kneeSpan
                    val comp = softKnee + kneeSpan * tanh(excess.toDouble()).toFloat()
                    if (amp >= 0f) comp else -comp
                }
                out[i] = min(32767.0f, max(-32768.0f, shaped)).roundToInt().toShort()
            }
            return out
        }
    }
}
