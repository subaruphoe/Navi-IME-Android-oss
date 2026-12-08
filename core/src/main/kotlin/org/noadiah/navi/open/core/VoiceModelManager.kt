package org.noadiah.navi.open.core

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 端側 `Qwen3-ASR-0.6B (WebGPU)` 模型與 ONNX Runtime WebGPU/WASM 執行期資產管理器
 * （內建中國大陸網路多鏡像競速與 `.part` 位元組級 HTTP `Range` 斷點續傳）。
 */
class VoiceModelManager(
    private val store: KeyValueStore = NaviSettingsStore.defaults,
    explicitRootDirectory: File? = null
) {
    enum class AssetGroup {
        RUNTIME,
        MODEL_WEIGHTS
    }

    data class AssetSpec(
        val relativePath: String,
        val group: AssetGroup,
        val mirrorURLs: List<String>,
        val minExpectedBytes: Long
    )

    sealed class ModelState {
        data object NotInstalled : ModelState()
        data class Downloading(
            val completedBytes: Long,
            val totalBytes: Long,
            val currentFile: String
        ) : ModelState()
        data class Installed(val totalBytes: Long) : ModelState()
        data class Failed(val message: String) : ModelState()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val customRootDir = explicitRootDirectory
    private val activeJob = AtomicReference<Job?>(null)

    val rootDirectory: File
        get() = customRootDir ?: defaultRootDirectory()

    private val _stateFlow = MutableStateFlow<ModelState>(ModelState.NotInstalled)
    val stateFlow: StateFlow<ModelState> = _stateFlow.asStateFlow()

    val state: ModelState
        get() = _stateFlow.value

    var activeMirrorHint: String = ""
        private set

    val isInstalled: Boolean
        get() = _stateFlow.value is ModelState.Installed

    init {
        val dir = rootDirectory
        if (!dir.exists()) dir.mkdirs()
        File(dir, "runtime/ort-wasm-simd-threaded.jsep.mjs").delete()
        File(dir, "runtime/ort-wasm-simd-threaded.jsep.wasm").delete()
        for (spec in requiredAssets) {
            if (spec.group == AssetGroup.RUNTIME) {
                val f = File(dir, spec.relativePath)
                if (f.exists() && f.length() < spec.minExpectedBytes) {
                    f.delete()
                    File(f.parentFile, f.name + ".part").delete()
                }
            }
        }
        refreshState()
        if (!isInstalled && hasCoreModelWeights(dir)) {
            startDownload()
        }
    }

    fun refreshState() {
        if (activeJob.get() != null) return
        val dir = rootDirectory
        if (isModelReady(dir)) {
            val total = computeTotalInstalledBytes(dir)
            _stateFlow.value = ModelState.Installed(total)
            store.setBoolean(NaviSettingsKey.voiceModelInstalledFlag, true)
        } else {
            _stateFlow.value = ModelState.NotInstalled
            store.setBoolean(NaviSettingsKey.voiceModelInstalledFlag, false)
        }
    }

    fun startDownload() {
        if (activeJob.get() != null) return
        val root = rootDirectory
        if (!root.exists()) root.mkdirs()
        _stateFlow.value = ModelState.Downloading(
            completedBytes = 0L,
            totalBytes = ESTIMATED_TOTAL_BYTES,
            currentFile = "測速選取最快鏡像…"
        )

        val job = scope.launch {
            try {
                var finishedBytes = 0L
                for (spec in requiredAssets) {
                    val dst = File(root, spec.relativePath)
                    if (dst.exists() && dst.length() >= spec.minExpectedBytes) {
                        finishedBytes += dst.length()
                    }
                }

                val fastestHost = raceFastestHost(
                    listOf(
                        "hf-mirror.com" to "$HF_CHINA_MIRROR_BASE/processor_config.json",
                        "huggingface.co" to "$HF_GLOBAL_BASE/processor_config.json"
                    )
                )
                if (fastestHost != null) {
                    activeMirrorHint = fastestHost
                }

                for (spec in requiredAssets) {
                    coroutineContext.ensureActive()
                    val dst = File(root, spec.relativePath)
                    if (dst.exists() && dst.length() >= spec.minExpectedBytes) {
                        continue
                    }

                    val shortName = dst.name
                    dst.parentFile?.mkdirs()

                    val orderedURLs = prioritizeURLs(spec.mirrorURLs, fastestHost)
                    val partFile = File(dst.parentFile, "${dst.name}.part")
                    if (partFile.exists() && partFile.length() < 2_000_000L) {
                        partFile.delete()
                    }

                    var lastError: Throwable = IOException("無法連線至語音模型伺服器")
                    var succeededSize: Long? = null

                    for (urlStr in orderedURLs) {
                        coroutineContext.ensureActive()
                        val baseDone = finishedBytes
                        try {
                            val bytes = downloadWithByteResume(
                                remoteURL = urlStr,
                                partFile = partFile,
                                destinationFile = dst,
                                minBytes = spec.minExpectedBytes,
                                isActiveCheck = { coroutineContext.ensureActive() },
                                onProgress = { currentBytes ->
                                    if (activeJob.get() != null) {
                                        _stateFlow.value = ModelState.Downloading(
                                            completedBytes = baseDone + currentBytes,
                                            totalBytes = maxOf(ESTIMATED_TOTAL_BYTES, baseDone + currentBytes),
                                            currentFile = shortName
                                        )
                                    }
                                }
                            )
                            succeededSize = bytes
                            break
                        } catch (t: Throwable) {
                            if (t is kotlinx.coroutines.CancellationException) throw t
                            lastError = t
                            continue
                        }
                    }

                    val fileBytes = succeededSize ?: throw lastError
                    finishedBytes += fileBytes
                }

                val total = computeTotalInstalledBytes(root)
                store.setBoolean(NaviSettingsKey.voiceModelInstalledFlag, true)
                if (!store.hasKey(NaviSettingsKey.voiceInputEnabled)) {
                    store.setBoolean(NaviSettingsKey.voiceInputEnabled, true)
                }
                _stateFlow.value = ModelState.Installed(total)
            } catch (_: kotlinx.coroutines.CancellationException) {
                activeJob.set(null)
                refreshState()
            } catch (t: Throwable) {
                _stateFlow.value = ModelState.Failed(t.message ?: "下載失敗")
            } finally {
                activeJob.compareAndSet(coroutineContext[Job], null)
            }
        }
        activeJob.set(job)
    }

    fun cancelDownload() {
        val job = activeJob.getAndSet(null)
        job?.cancel()
        refreshState()
    }

    fun deleteInstalledModel() {
        cancelDownload()
        val root = rootDirectory
        File(root, "models").deleteRecursively()
        File(root, "runtime").deleteRecursively()
        store.setBoolean(NaviSettingsKey.voiceModelInstalledFlag, false)
        _stateFlow.value = ModelState.NotInstalled
    }

    companion object {
        val shared: VoiceModelManager by lazy { VoiceModelManager() }

        const val HF_CHINA_MIRROR_BASE = "https://hf-mirror.com/danyalmalik/Qwen3-ASR-0.6B-ONNX-WebGPU/resolve/main"
        const val HF_GLOBAL_BASE = "https://huggingface.co/danyalmalik/Qwen3-ASR-0.6B-ONNX-WebGPU/resolve/main"

        const val NPM_MIRROR_ORT_BASE = "https://registry.npmmirror.com/onnxruntime-web/1.31.1/files/dist"
        const val JSD_CHINA_ORT_BASE = "https://cdn.jsdmirror.com/npm/onnxruntime-web@1.31.1/dist"
        const val JSD_GLOBAL_ORT_BASE = "https://cdn.jsdelivr.net/npm/onnxruntime-web@1.31.1/dist"

        const val JSD_CHINA_TRANSFORMERS_URL = "https://cdn.jsdmirror.com/npm/@huggingface/transformers@4.3.2/dist/transformers.min.js"
        const val UNPKG_TRANSFORMERS_URL = "https://unpkg.com/@huggingface/transformers@4.3.2/dist/transformers.min.js"
        const val JSD_GLOBAL_TRANSFORMERS_URL = "https://cdn.jsdelivr.net/npm/@huggingface/transformers@4.3.2/dist/transformers.min.js"

        const val ESTIMATED_TOTAL_BYTES = 711_320_000L

        private val httpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .callTimeout(7200, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        }

        private val probeClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(3500, TimeUnit.MILLISECONDS)
                .readTimeout(3500, TimeUnit.MILLISECONDS)
                .callTimeout(3800, TimeUnit.MILLISECONDS)
                .followRedirects(true)
                .build()
        }

        private fun modelMirrors(file: String): List<String> {
            val region = Locale.getDefault().country.uppercase(Locale.ROOT)
            val tz = TimeZone.getDefault().id
            val isChina = region == "CN" || tz == "Asia/Shanghai" || tz == "Asia/Chongqing" || tz == "Asia/Urumqi"
            return if (isChina) {
                listOf("$HF_CHINA_MIRROR_BASE/$file", "$HF_GLOBAL_BASE/$file")
            } else {
                listOf("$HF_GLOBAL_BASE/$file", "$HF_CHINA_MIRROR_BASE/$file")
            }
        }

        private fun ortMirrors(file: String): List<String> = listOf(
            "$NPM_MIRROR_ORT_BASE/$file",
            "$JSD_CHINA_ORT_BASE/$file",
            "$JSD_GLOBAL_ORT_BASE/$file"
        )

        val requiredAssets: List<AssetSpec> = listOf(
            AssetSpec("runtime/ort.webgpu.min.mjs", AssetGroup.RUNTIME, ortMirrors("ort.webgpu.min.mjs"), 69_500L),
            AssetSpec("runtime/ort-wasm-simd-threaded.asyncify.mjs", AssetGroup.RUNTIME, ortMirrors("ort-wasm-simd-threaded.asyncify.mjs"), 52_000L),
            AssetSpec("runtime/ort-wasm-simd-threaded.asyncify.wasm", AssetGroup.RUNTIME, ortMirrors("ort-wasm-simd-threaded.asyncify.wasm"), 28_000_000L),
            AssetSpec(
                "runtime/transformers.min.js",
                AssetGroup.RUNTIME,
                listOf(JSD_CHINA_TRANSFORMERS_URL, JSD_GLOBAL_TRANSFORMERS_URL, UNPKG_TRANSFORMERS_URL),
                300_000L
            ),
            AssetSpec("models/qwen3-asr-0.6b-webgpu/processor_config.json", AssetGroup.MODEL_WEIGHTS, modelMirrors("processor_config.json"), 100L),
            AssetSpec("models/qwen3-asr-0.6b-webgpu/tokenizer_config.json", AssetGroup.MODEL_WEIGHTS, modelMirrors("tokenizer_config.json"), 500L),
            AssetSpec("models/qwen3-asr-0.6b-webgpu/tokenizer.json", AssetGroup.MODEL_WEIGHTS, modelMirrors("tokenizer.json"), 5_000_000L),
            AssetSpec("models/qwen3-asr-0.6b-webgpu/embed.onnx", AssetGroup.MODEL_WEIGHTS, modelMirrors("embed.onnx"), 80_000_000L),
            AssetSpec("models/qwen3-asr-0.6b-webgpu/audio.onnx", AssetGroup.MODEL_WEIGHTS, modelMirrors("audio.onnx"), 180_000_000L),
            AssetSpec("models/qwen3-asr-0.6b-webgpu/lm/model.onnx", AssetGroup.MODEL_WEIGHTS, modelMirrors("lm/model.onnx"), 100_000L),
            AssetSpec("models/qwen3-asr-0.6b-webgpu/lm/model.onnx.data", AssetGroup.MODEL_WEIGHTS, modelMirrors("lm/model.onnx.data"), 300_000_000L)
        )

        fun defaultRootDirectory(): File {
            val dir = File(NaviSettingsStore.appSupportDirectory, "NaviVoiceModel")
            if (!dir.exists()) dir.mkdirs()
            return dir
        }

        fun hasCoreModelWeights(directory: File = defaultRootDirectory()): Boolean {
            return requiredAssets.filter { it.group == AssetGroup.MODEL_WEIGHTS }.all { spec ->
                val f = File(directory, spec.relativePath).canonicalFile
                f.exists() && f.length() >= spec.minExpectedBytes
            }
        }

        fun isModelReady(directory: File = defaultRootDirectory()): Boolean {
            return requiredAssets.all { spec ->
                val f = File(directory, spec.relativePath).canonicalFile
                f.exists() && f.length() >= spec.minExpectedBytes
            }
        }

        private fun computeTotalInstalledBytes(root: File): Long {
            var sum = 0L
            for (spec in requiredAssets) {
                val f = File(root, spec.relativePath).canonicalFile
                if (f.exists()) sum += f.length()
            }
            return maxOf(sum, ESTIMATED_TOTAL_BYTES)
        }

        private fun prioritizeURLs(urls: List<String>, preferredHost: String?): List<String> {
            if (preferredHost.isNullOrEmpty()) return urls
            val matched = urls.filter { it.contains(preferredHost) }
            val rest = urls.filter { !it.contains(preferredHost) }
            return matched + rest
        }

        private suspend fun raceFastestHost(probes: List<Pair<String, String>>): String? = coroutineScope {
            val jobs = probes.map { (host, url) ->
                async(Dispatchers.IO) {
                    try {
                        val req = Request.Builder()
                            .url(url)
                            .get()
                            .header("Range", "bytes=0-63")
                            .build()
                        probeClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) return@async null
                            val ctype = (resp.header("Content-Type") ?: "").lowercase(Locale.ROOT)
                            if (ctype.contains("text/html")) return@async null
                            val bytes = resp.body?.bytes() ?: return@async null
                            val firstNonSpace = bytes.firstOrNull { b ->
                                b != 0x20.toByte() && b != 0x0A.toByte() && b != 0x0D.toByte() && b != 0x09.toByte()
                            }
                            if (firstNonSpace == '{'.code.toByte()) host else null
                        }
                    } catch (_: Throwable) {
                        null
                    }
                }
            }
            var winner: String? = null
            val remaining = jobs.toMutableList()
            while (remaining.isNotEmpty() && winner == null) {
                val finished = select {
                    remaining.forEach { d ->
                        d.onAwait { res -> d to res }
                    }
                }
                remaining.remove(finished.first)
                if (finished.second != null) {
                    winner = finished.second
                }
            }
            jobs.forEach { it.cancel() }
            winner
        }

        private fun downloadWithByteResume(
            remoteURL: String,
            partFile: File,
            destinationFile: File,
            minBytes: Long,
            allowRangeRetry: Boolean = true,
            isActiveCheck: () -> Unit,
            onProgress: (Long) -> Unit
        ): Long {
            val existingBytes = if (partFile.exists()) partFile.length() else 0L
            val reqBuilder = Request.Builder().url(remoteURL).get()
            if (existingBytes > 0L) {
                reqBuilder.header("Range", "bytes=$existingBytes-")
            }

            var writtenTotal = 0L
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val code = resp.code
                val ctype = (resp.header("Content-Type") ?: "").lowercase(Locale.ROOT)
                if (ctype.contains("text/html")) {
                    partFile.delete()
                    throw IOException("Unexpected HTML response")
                }

                val appendMode: Boolean
                when {
                    code == 206 && existingBytes > 0L -> {
                        appendMode = true
                        writtenTotal = existingBytes
                    }
                    code in 200..299 -> {
                        appendMode = false
                        writtenTotal = 0L
                        partFile.delete()
                    }
                    code == 416 && existingBytes > 0L && allowRangeRetry -> {
                        partFile.delete()
                        return downloadWithByteResume(
                            remoteURL = remoteURL,
                            partFile = partFile,
                            destinationFile = destinationFile,
                            minBytes = minBytes,
                            allowRangeRetry = false,
                            isActiveCheck = isActiveCheck,
                            onProgress = onProgress
                        )
                    }
                    else -> throw IOException("HTTP $code")
                }

                val body = resp.body ?: throw IOException("Empty response body")
                onProgress(writtenTotal)
                val buf = ByteArray(65_536)
                FileOutputStream(partFile, appendMode).use { fos ->
                    body.byteStream().use { input ->
                        var lastUiReport = System.currentTimeMillis()
                        while (true) {
                            isActiveCheck()
                            val n = input.read(buf)
                            if (n < 0) break
                            if (n > 0) {
                                fos.write(buf, 0, n)
                                writtenTotal += n
                                val now = System.currentTimeMillis()
                                if (now - lastUiReport >= 120L) {
                                    lastUiReport = now
                                    onProgress(writtenTotal)
                                }
                            }
                        }
                    }
                }
                onProgress(writtenTotal)
            }

            if (writtenTotal < minBytes) {
                partFile.delete()
                throw IOException("Downloaded file too small: $writtenTotal < $minBytes")
            }
            if (destinationFile.exists()) destinationFile.delete()
            if (!partFile.renameTo(destinationFile)) {
                partFile.copyTo(destinationFile, overwrite = true)
                partFile.delete()
            }
            return writtenTotal
        }
    }
}
