package org.noadiah.navi.open.ui.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.noadiah.navi.open.core.NaviI18n
import org.noadiah.navi.open.core.NaviSettingsKey
import org.noadiah.navi.open.core.NaviSettingsStore
import org.noadiah.navi.open.core.ScriptOutput
import org.noadiah.navi.open.core.VoiceDebugLogger
import org.noadiah.navi.open.core.VoiceModelManager
import org.noadiah.navi.open.voice.VoiceTouchAreaEvaluator
import java.util.Locale
import kotlinx.coroutines.delay

private fun hasRecordAudioPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

private fun formatMegabytes(bytes: Long): String {
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.0f MB", mb)
}

@Composable
fun VoiceInputSummaryRow(
    script: ScriptOutput,
    settingsRevision: Int = 0,
    onClick: () -> Unit
) {
    val store = NaviSettingsStore.defaults
    val modelState by VoiceModelManager.shared.stateFlow.collectAsState()
    val t = { key: String -> NaviI18n.text(key, script) }

    val enabled = remember(settingsRevision) {
        store.getBoolean(NaviSettingsKey.VOICE_INPUT_ENABLED, false)
    }
    val summary = when {
        !enabled -> t("已關閉")
        modelState is VoiceModelManager.ModelState.Installed -> t("本地離線 · 已就緒")
        modelState is VoiceModelManager.ModelState.Downloading -> t("下載中")
        else -> t("未下載模型")
    }

    SettingsNavRow(
        title = t("增強語音輸入"),
        value = summary,
        onClick = onClick
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceInputSettingsScreen(
    script: ScriptOutput,
    onBack: () -> Unit,
    onSettingsChanged: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val store = NaviSettingsStore.defaults
    val t = { key: String -> NaviI18n.text(key, script) }

    var enabled by remember { mutableStateOf(store.getBoolean(NaviSettingsKey.VOICE_INPUT_ENABLED, false)) }
    var touchThresholdDp by remember {
        mutableFloatStateOf(
            store.getDouble(NaviSettingsKey.VOICE_TOUCH_RADIUS_THRESHOLD, 30.0)
                .toFloat()
                .coerceIn(22f, 42f)
        )
    }
    var micGranted by remember { mutableStateOf(hasRecordAudioPermission(context)) }
    var permissionRequestedOnce by remember { mutableStateOf(false) }
    var showDebugLog by remember { mutableStateOf(false) }
    var debugLogText by remember { mutableStateOf("") }
    var debugTick by remember { mutableIntStateOf(0) }

    val modelState by VoiceModelManager.shared.stateFlow.collectAsState()

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        micGranted = granted
        permissionRequestedOnce = true
    }

    LaunchedEffect(Unit) {
        VoiceModelManager.shared.refreshState()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                micGranted = hasRecordAudioPermission(context)
                VoiceModelManager.shared.refreshState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(showDebugLog, debugTick) {
        if (showDebugLog) {
            debugLogText = VoiceDebugLogger.readLog()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t("增強語音輸入")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = t("返回")
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 1. 總開關與權限提醒
            SettingsSection(
                footer = t("開啟後扗鍵盤區大面積指腹撳牢約 0.3 秒即可發起增強語音聽寫，鬆手後自動重排上屏。")
            ) {
                SettingsSwitchRow(
                    title = t("啟用增強語音輸入"),
                    checked = enabled,
                    onCheckedChange = { next ->
                        enabled = next
                        store.setBoolean(NaviSettingsKey.VOICE_INPUT_ENABLED, next)
                        onSettingsChanged()
                        if (next && !hasRecordAudioPermission(context)) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                )
            }

            if (enabled && !micGranted) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = t("需要咪克風權限才好聽儂講上海閑話。"),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    if (!permissionRequestedOnce) {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    } else {
                                        val intent = Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", context.packageName, null)
                                        )
                                        context.startActivity(intent)
                                    }
                                }
                            ) {
                                Text(t("授權咪克風"))
                            }
                            if (permissionRequestedOnce) {
                                OutlinedButton(
                                    onClick = {
                                        val intent = Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", context.packageName, null)
                                        )
                                        context.startActivity(intent)
                                    }
                                ) {
                                    Text(t("系統設定"))
                                }
                            }
                        }
                    }
                }
            }

            // 2. 本地 Qwen3-ASR 離線模型管理
            SettingsSection(
                header = t("本地語音模型（Qwen3-ASR 0.6B）"),
                footer = t("本地 Qwen3-ASR 模型完全離線運行於裝置上，無需網絡且全程保護私隱；首次下載約 678 MB，內置中國／全球雙源自動競速與斷點續傳。")
            ) {
                VoiceModelDownloadRows(
                    script = script,
                    modelState = modelState
                )
            }

            // 4. 大面積按壓靈敏度
            SettingsSection(
                header = t("指腹按壓靈敏度"),
                footer = t("打字時用拇指指腹大面積按牢鍵盤約 0.3 秒即可發起語音；值越細越容易觸發。")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = t("觸發接觸直徑閾值"),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "${touchThresholdDp.toInt()} dp",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Slider(
                        value = touchThresholdDp,
                        onValueChange = { next ->
                            touchThresholdDp = next
                            store.setDouble(NaviSettingsKey.VOICE_TOUCH_RADIUS_THRESHOLD, next.toDouble())
                            onSettingsChanged()
                        },
                        valueRange = 22f..42f,
                        track = { sliderState ->
                            SliderDefaults.Track(
                                sliderState = sliderState,
                                drawStopIndicator = null,
                                thumbTrackGapSize = 0.dp
                            )
                        }
                    )
                    VoiceTouchCalibrationPad(
                        thresholdDp = touchThresholdDp,
                        script = script
                    )
                }
            }

            // 5. 調試日誌（折疊展開）
            SettingsSection(header = t("診斷")) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showDebugLog = !showDebugLog }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = t("語音引擎日誌"),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = if (showDebugLog) t("收起") else t("展開"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (showDebugLog) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = debugLogText.ifBlank { t("暫無日誌") },
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 12,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("NaviVoiceLog", debugLogText))
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(t("拷貝"))
                            }
                            TextButton(
                                onClick = {
                                    VoiceDebugLogger.clear()
                                    debugTick += 1
                                }
                            ) {
                                Text(t("清空"))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VoiceModelDownloadRows(
    script: ScriptOutput,
    modelState: VoiceModelManager.ModelState
) {
    val t = { key: String -> NaviI18n.text(key, script) }

    when (modelState) {
        is VoiceModelManager.ModelState.NotInstalled -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CloudDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = t("離線識別模型未下載"),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = formatMegabytes(VoiceModelManager.ESTIMATED_TOTAL_BYTES),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(onClick = { VoiceModelManager.shared.startDownload() }) {
                    Text(t("下載"))
                }
            }
        }
        is VoiceModelManager.ModelState.Downloading -> {
            val total = modelState.totalBytes.coerceAtLeast(1L)
            val fraction = (modelState.completedBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = modelState.currentFile.ifBlank { t("下載中") },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${(fraction * 100f).toInt()}%",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                    gapSize = 0.dp,
                    drawStopIndicator = {}
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${formatMegabytes(modelState.completedBytes)} / ${formatMegabytes(total)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = { VoiceModelManager.shared.cancelDownload() }) {
                        Text(t("取消"))
                    }
                }
            }
        }
        is VoiceModelManager.ModelState.Installed -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CloudDone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = t("模型已就緒（離線可用）"),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = formatMegabytes(modelState.totalBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { VoiceModelManager.shared.deleteInstalledModel() }) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = t("刪除脫"),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
        is VoiceModelManager.ModelState.Failed -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${t("下載失敗")}：${modelState.message}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { VoiceModelManager.shared.startDownload() }) {
                        Text(t("重試"))
                    }
                    OutlinedButton(onClick = { VoiceModelManager.shared.deleteInstalledModel() }) {
                        Text(t("清理"))
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceTouchCalibrationPad(
    thresholdDp: Float,
    script: ScriptOutput
) {
    val density = LocalDensity.current.density
    val t = { key: String -> NaviI18n.text(key, script) }

    var isPressed by remember { mutableStateOf(false) }
    var pressToken by remember { mutableIntStateOf(0) }
    var lastSample by remember { mutableStateOf<VoiceTouchAreaEvaluator.Sample?>(null) }
    var heldTriggered by remember { mutableStateOf(false) }
    var currentThresholdDp by remember { mutableFloatStateOf(thresholdDp) }
    currentThresholdDp = thresholdDp

    LaunchedEffect(isPressed, pressToken, lastSample?.isLargeArea) {
        if (isPressed && lastSample?.isLargeArea == true && !heldTriggered) {
            delay(330L)
            if (isPressed && lastSample?.isLargeArea == true) {
                heldTriggered = true
            }
        }
    }

    val containerColor = when {
        heldTriggered -> MaterialTheme.colorScheme.primaryContainer
        lastSample?.isLargeArea == true && isPressed -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp),
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (heldTriggered) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            }
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AndroidView(
                factory = { ctx ->
                    View(ctx).apply {
                        setOnTouchListener { v, ev ->
                            when (ev.actionMasked) {
                                MotionEvent.ACTION_DOWN -> {
                                    v.parent?.requestDisallowInterceptTouchEvent(true)
                                    isPressed = true
                                    heldTriggered = false
                                    pressToken += 1
                                    lastSample = VoiceTouchAreaEvaluator.evaluate(
                                        ev,
                                        0,
                                        currentThresholdDp,
                                        density
                                    )
                                }
                                MotionEvent.ACTION_MOVE -> {
                                    lastSample = VoiceTouchAreaEvaluator.evaluate(
                                        ev,
                                        0,
                                        currentThresholdDp,
                                        density
                                    )
                                }
                                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                    v.parent?.requestDisallowInterceptTouchEvent(false)
                                    isPressed = false
                                }
                            }
                            true
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = when {
                        heldTriggered -> t("已觸發！箇個面積好開始語音輸入")
                        else -> t("按牢箇𡍲試一試指腹靈敏度")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (heldTriggered) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (heldTriggered) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                val s = lastSample
                if (heldTriggered) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                } else if (s != null) {
                    val valueText = if (s.effectiveMajor > 0f) {
                        "${"%.1f".format(s.effectiveMajor)} / ${"%.1f".format(s.threshold)}"
                    } else {
                        "${"%.2f".format(s.size)} / ${"%.2f".format(s.threshold)}"
                    }
                    Text(
                        text = valueText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
