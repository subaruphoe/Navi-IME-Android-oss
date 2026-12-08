package org.noadiah.navi.open.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.ContextCompat
import org.noadiah.navi.open.core.ASRCandidateToken
import org.noadiah.navi.open.core.ASRObservedUnit
import org.noadiah.navi.open.core.VoiceAudioProcessor
import org.noadiah.navi.open.core.VoiceDebugLogger
import org.noadiah.navi.open.core.VoiceModelManager
import org.noadiah.navi.open.core.VoiceRecognitionMode
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Android 原生鍵盤本地離線語音錄音與識別引擎：
 * - 錄音層採用原生 `AudioRecord` (`VOICE_RECOGNITION`, 16 kHz, 16-bit mono)，零 WebRTC 啟動延遲；
 * - 本地離線模式：僅在觸發時惰性建立 1×1 離屏 `WebView` 執行 `Qwen3-ASR-0.6B (WebGPU/WASM)`，平時零 WebView 記憶體佔用。
 */
class AndroidVoiceEngine(private val context: Context) {

    sealed class StartFailure {
        data object MicPermissionDenied : StartFailure()
        data object MicBusyOrUnavailable : StartFailure()
        data class WorkerUnavailable(val message: String) : StartFailure()
    }

    var onRecordingStarted: (() -> Unit)? = null
    var onStartFailure: ((StartFailure) -> Unit)? = null
    var onAudioMeter: ((VoiceAudioProcessor.MeterSnapshot) -> Unit)? = null
    var onPartialTranscript: ((String, String) -> Unit)? = null
    var onLoadProgress: ((String) -> Unit)? = null
    var onModelLoaded: (() -> Unit)? = null
    var onFinalUnits: ((List<ASRObservedUnit>) -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val isRecording = AtomicBoolean(false)
    private val isAborted = AtomicBoolean(false)
    private val activeUtteranceId = AtomicInteger(0)

    private var recordThread: Thread? = null
    private var audioRecord: AudioRecord? = null
    private val samplesLock = Any()
    private val recordedSamples = ArrayList<Short>(32_000)

    private var activeMode = VoiceRecognitionMode.LOCAL
    private var finalizeJob: Job? = null

    private var webView: WebView? = null
    private var isWorkerReady = false
    private val pendingLocalRunnables = ArrayList<() -> Unit>()

    fun isRecordPermissionGranted(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun startRecording(mode: VoiceRecognitionMode) {
        if (!isRecordPermissionGranted()) {
            onStartFailure?.invoke(StartFailure.MicPermissionDenied)
            return
        }

        abortRecording()
        isAborted.set(false)
        activeMode = mode
        activeUtteranceId.incrementAndGet()
        synchronized(samplesLock) { recordedSamples.clear() }

        if (VoiceModelManager.isModelReady()) {
            mainHandler.post { ensureWebViewInitialized() }
        }

        val started = startAudioRecordLoop()
        if (!started) {
            onStartFailure?.invoke(StartFailure.MicBusyOrUnavailable)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioRecordLoop(): Boolean {
        val minBufBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200 * 2)

        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBufBytes * 2
            )
        } catch (t: Throwable) {
            VoiceDebugLogger.log("VOICE-MIC", "AudioRecord init failed: ${t.message}")
            return false
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            VoiceDebugLogger.log("VOICE-MIC", "AudioRecord state != INITIALIZED")
            try { record.release() } catch (_: Throwable) {}
            return false
        }

        audioRecord = record
        isRecording.set(true)

        val thread = Thread({
            val buf = ShortArray(640) // 40ms @ 16kHz
            var notifiedStart = false
            try {
                record.startRecording()
                if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    mainHandler.post { onStartFailure?.invoke(StartFailure.MicBusyOrUnavailable) }
                    return@Thread
                }
                while (isRecording.get() && !isAborted.get()) {
                    val readCount = record.read(buf, 0, buf.size)
                    if (readCount > 0) {
                        val chunk = if (readCount == buf.size) buf.copyOf() else buf.copyOfRange(0, readCount)
                        if (!notifiedStart) {
                            notifiedStart = true
                            mainHandler.post {
                                if (!isAborted.get()) onRecordingStarted?.invoke()
                            }
                        }
                        synchronized(samplesLock) {
                            if (recordedSamples.size < MAX_RECORD_SAMPLES) {
                                val remaining = MAX_RECORD_SAMPLES - recordedSamples.size
                                val toAdd = min(chunk.size, remaining)
                                for (i in 0 until toAdd) recordedSamples.add(chunk[i])
                            }
                        }
                        val meter = VoiceAudioProcessor.computeMeter(chunk)
                        mainHandler.post {
                            if (isRecording.get() && !isAborted.get()) {
                                onAudioMeter?.invoke(meter)
                            }
                        }
                    } else if (readCount < 0) {
                        break
                    }
                }
            } catch (t: Throwable) {
                VoiceDebugLogger.log("VOICE-MIC", "record loop error: ${t.message}")
                if (!notifiedStart) {
                    mainHandler.post { onStartFailure?.invoke(StartFailure.MicBusyOrUnavailable) }
                }
            } finally {
                try { record.stop() } catch (_: Throwable) {}
                try { record.release() } catch (_: Throwable) {}
            }
        }, "navi.voiceAudio")
        recordThread = thread
        thread.start()
        return true
    }

    fun stopAndFinalize() {
        val uttId = activeUtteranceId.get()
        stopAudioCaptureOnly()
        val raw = synchronized(samplesLock) { recordedSamples.toShortArray() }
        if (raw.size < 1600) {
            if (raw.isEmpty()) {
                onError?.invoke("嘸沒聽着有效語音")
            } else {
                onFinalUnits?.invoke(emptyList())
            }
            return
        }

        finalizeLocalUtterance(uttId, raw)
    }

    fun abortRecording() {
        isAborted.set(true)
        activeUtteranceId.incrementAndGet()
        finalizeJob?.cancel()
        finalizeJob = null
        stopAudioCaptureOnly()
        synchronized(samplesLock) { recordedSamples.clear() }
        mainHandler.post {
            if (isWorkerReady) {
                webView?.evaluateJavascript("window.naviLocalAsrBridge?.abortTranscribe();", null)
            }
        }
    }

    fun trimMemory() {
        if (isRecording.get() || finalizeJob?.isActive == true) return
        mainHandler.post {
            webView?.let { wv ->
                try {
                    wv.stopLoading()
                    wv.destroy()
                } catch (_: Throwable) {
                }
            }
            webView = null
            isWorkerReady = false
            pendingLocalRunnables.clear()
        }
    }

    private fun stopAudioCaptureOnly() {
        isRecording.set(false)
        val t = recordThread
        recordThread = null
        if (t != null && t !== Thread.currentThread()) {
            try { t.join(250L) } catch (_: InterruptedException) {}
        }
        audioRecord = null
    }

    private fun finalizeLocalUtterance(uttId: Int, rawSamples: ShortArray) {
        if (!VoiceModelManager.isModelReady()) {
            onError?.invoke("請先扗 Navi 設定下載本地語音模型")
            return
        }
        scope.launch {
            val norm = VoiceAudioProcessor.normalizeGain(rawSamples)
            val b64 = VoiceAudioProcessor.encodeNormalizedInt16Base64(norm.samples16k)
            withContext(Dispatchers.Main) {
                if (uttId != activeUtteranceId.get() || isAborted.get()) return@withContext
                runWhenWorkerReady {
                    if (uttId != activeUtteranceId.get() || isAborted.get()) return@runWhenWorkerReady
                    val escaped = JSONObject.quote(b64)
                    webView?.evaluateJavascript(
                        "window.naviLocalAsrBridge?.encodeStage1Int16Base64($uttId, $escaped);",
                        null
                    )
                }
            }
        }
    }

    private fun runWhenWorkerReady(action: () -> Unit) {
        ensureWebViewInitialized()
        if (isWorkerReady) {
            action()
        } else {
            pendingLocalRunnables.add(action)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWebViewInitialized() {
        if (webView != null) return
        isWorkerReady = false
        val wv = WebView(context.applicationContext)
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            mediaPlaybackRequiresUserGesture = false
        }
        wv.addJavascriptInterface(LocalAsrJsBridge(), "naviAndroidAsr")
        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val url = request?.url ?: return null
                if (url.host != LOCAL_ASR_HOST) return null
                return serveLocalAssetOrModel(url, request.requestHeaders ?: emptyMap())
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                VoiceDebugLogger.log("LOCAL-ASR", "WebView renderer gone (didCrash=${detail?.didCrash()})")
                mainHandler.post {
                    webView?.destroy()
                    webView = null
                    isWorkerReady = false
                    pendingLocalRunnables.clear()
                    onError?.invoke("本地模型記憶體弗夠重啟仔，請再試一記")
                }
                return true
            }
        }
        webView = wv
        wv.loadUrl("https://$LOCAL_ASR_HOST/worker/asr_worker.html")
    }

    private fun serveLocalAssetOrModel(url: Uri, headers: Map<String, String>): WebResourceResponse {
        val path = url.path?.trimStart('/') ?: ""
        val mime = when {
            path.endsWith(".html") -> "text/html"
            path.endsWith(".js") || path.endsWith(".mjs") -> "application/javascript"
            path.endsWith(".wasm") -> "application/wasm"
            path.endsWith(".json") -> "application/json"
            else -> "application/octet-stream"
        }

        val corsHeaders = mutableMapOf(
            "Access-Control-Allow-Origin" to "*",
            "Access-Control-Allow-Methods" to "GET, HEAD, OPTIONS",
            "Access-Control-Allow-Headers" to "Range, Content-Type",
            "Accept-Ranges" to "bytes"
        )

        if (path.startsWith("worker/")) {
            val rel = path.removePrefix("worker/")
            return try {
                val stream = context.assets.open("asr_worker/$rel")
                WebResourceResponse(mime, "UTF-8", 200, "OK", corsHeaders, stream)
            } catch (_: Throwable) {
                WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", corsHeaders, "".byteInputStream())
            }
        }

        if (path.startsWith("runtime/") || path.startsWith("models/")) {
            val file = File(VoiceModelManager.shared.rootDirectory, path)
            if (!file.exists() || !file.isFile) {
                return WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", corsHeaders, "".byteInputStream())
            }
            val totalLen = file.length()
            val rangeHeader = headers.entries.firstOrNull { it.key.equals("Range", ignoreCase = true) }?.value
            if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                val parsed = parseByteRange(rangeHeader.removePrefix("bytes=").trim(), totalLen)
                if (parsed != null) {
                    val (start, end) = parsed
                    val len = end - start + 1L
                    corsHeaders["Content-Range"] = "bytes $start-$end/$totalLen"
                    corsHeaders["Content-Length"] = len.toString()
                    return WebResourceResponse(
                        mime,
                        if (mime == "application/json" || mime == "application/javascript") "UTF-8" else null,
                        206,
                        "Partial Content",
                        corsHeaders,
                        BoundedFileRangeInputStream(file, start, len)
                    )
                }
            }
            corsHeaders["Content-Length"] = totalLen.toString()
            return WebResourceResponse(
                mime,
                if (mime == "application/json" || mime == "application/javascript") "UTF-8" else null,
                200,
                "OK",
                corsHeaders,
                FileInputStream(file)
            )
        }

        return WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", corsHeaders, "".byteInputStream())
    }

    private fun parseByteRange(spec: String, totalLen: Long): Pair<Long, Long>? {
        if (totalLen <= 0L) return null
        val dashIdx = spec.indexOf('-')
        if (dashIdx < 0) return null
        val startPart = spec.substring(0, dashIdx).trim()
        val endPart = spec.substring(dashIdx + 1).trim()
        val start = if (startPart.isEmpty()) {
            val suffix = endPart.toLongOrNull() ?: return null
            (totalLen - suffix).coerceAtLeast(0L)
        } else {
            startPart.toLongOrNull() ?: return null
        }
        val end = if (endPart.isEmpty() || startPart.isEmpty()) {
            totalLen - 1L
        } else {
            (endPart.toLongOrNull() ?: return null).coerceAtMost(totalLen - 1L)
        }
        return if (start <= end && start < totalLen) start to end else null
    }

    private inner class LocalAsrJsBridge {
        @JavascriptInterface
        fun postMessage(rawJson: String) {
            val obj = try { JSONObject(rawJson) } catch (_: Throwable) { return }
            val type = obj.optString("type")
            mainHandler.post {
                when (type) {
                    "ready" -> {
                        isWorkerReady = true
                        val queued = pendingLocalRunnables.toList()
                        pendingLocalRunnables.clear()
                        queued.forEach { it() }
                    }
                    "debug" -> VoiceDebugLogger.log("LOCAL-ASR", obj.optString("message"))
                    "loadProgress" -> {
                        val uttId = obj.optInt("utteranceId", activeUtteranceId.get())
                        if (uttId == activeUtteranceId.get()) {
                            onLoadProgress?.invoke(obj.optString("status"))
                        }
                    }
                    "loaded" -> onModelLoaded?.invoke()
                    "stage1Encoded" -> {
                        val uttId = obj.optInt("utteranceId", -1)
                        if (uttId == activeUtteranceId.get() && !isAborted.get()) {
                            val embedsB64 = obj.optString("embedsB64")
                            val audioLen = obj.optInt("audioLen", 0)
                            val audioSec = obj.optDouble("audioSec", 0.0)
                            val escaped = JSONObject.quote(embedsB64)
                            webView?.evaluateJavascript(
                                "window.naviLocalAsrBridge?.decodeStage2EmbedsBase64($uttId, $escaped, $audioLen, $audioSec);",
                                null
                            )
                        }
                    }
                    "partial" -> {
                        val uttId = obj.optInt("utteranceId", -1)
                        if (uttId == activeUtteranceId.get() && !isAborted.get()) {
                            onPartialTranscript?.invoke(obj.optString("stableText"), obj.optString("tailText"))
                        }
                    }
                    "final" -> {
                        val uttId = obj.optInt("utteranceId", -1)
                        if (uttId == activeUtteranceId.get() && !isAborted.get()) {
                            val unitsArr = obj.optJSONArray("units") ?: JSONArray()
                            val units = ArrayList<ASRObservedUnit>(unitsArr.length())
                            for (i in 0 until unitsArr.length()) {
                                val uObj = unitsArr.optJSONObject(i) ?: continue
                                val text = uObj.optString("text")
                                if (text.isEmpty()) continue
                                val prob = uObj.optDouble("prob", 0.9)
                                val altArr = uObj.optJSONArray("alternatives") ?: JSONArray()
                                val alts = ArrayList<ASRCandidateToken>(altArr.length())
                                for (j in 0 until altArr.length()) {
                                    val aObj = altArr.optJSONObject(j) ?: continue
                                    val aText = aObj.optString("text")
                                    if (aText.isNotEmpty()) {
                                        alts.add(ASRCandidateToken(aText, aObj.optDouble("prob", 0.08)))
                                    }
                                }
                                units.add(ASRObservedUnit(text, prob, alts))
                            }
                            onFinalUnits?.invoke(units)
                        }
                    }
                    "error" -> {
                        val uttId = obj.optInt("utteranceId", activeUtteranceId.get())
                        if (uttId == activeUtteranceId.get() && !isAborted.get()) {
                            onError?.invoke(obj.optString("message").ifBlank { "語音識別失敗" })
                        }
                    }
                }
            }
        }
    }

    private class BoundedFileRangeInputStream(
        file: File,
        startOffset: Long,
        private var remaining: Long
    ) : InputStream() {
        private val raf = RandomAccessFile(file, "r").apply { seek(startOffset) }

        override fun read(): Int {
            if (remaining <= 0L) return -1
            val b = raf.read()
            if (b >= 0) remaining -= 1L
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0L) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val n = raf.read(b, off, toRead)
            if (n > 0) remaining -= n.toLong()
            return n
        }

        override fun close() {
            raf.close()
        }
    }

    companion object {
        private const val SAMPLE_RATE = 16_000
        private const val MAX_RECORD_SAMPLES = SAMPLE_RATE * 60
        private const val LOCAL_ASR_HOST = "navi-asr.local"
    }
}
