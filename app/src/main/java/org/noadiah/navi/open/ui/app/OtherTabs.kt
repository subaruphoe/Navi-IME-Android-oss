package org.noadiah.navi.open.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.noadiah.navi.open.core.EngineOptions
import org.noadiah.navi.open.core.LexiconEntry
import org.noadiah.navi.open.core.NaviI18n
import org.noadiah.navi.open.core.NaviLexiconEngine
import org.noadiah.navi.open.core.SampleLexiconEngine
import org.noadiah.navi.open.core.ScriptOutput
import org.noadiah.navi.open.core.Wugniu
import org.noadiah.navi.open.data.NaviRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 試打頁：對齊 iOS `OtherTabs.swift` `TryoutView`，提供自動聚焦之圓角多行輸入區以喚起系統鍵盤試打。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TryoutView(
    script: ScriptOutput = ScriptOutput.TRADITIONAL,
    settingsRevision: Int = 0,
    onBack: (() -> Unit)? = null
) {
    fun t(key: String) = NaviI18n.text(key, script)
    var text by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = t("試打"),
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("返回"))
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = 820.dp)
                    .fillMaxSize()
                    .padding(16.dp)
                    .background(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(24.dp)
                    )
                    .padding(20.dp)
            ) {
                if (text.isEmpty()) {
                    Text(
                        text = t("試試隨便打打字..."),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxSize()
                        .focusRequester(focusRequester)
                )
            }
        }
    }
}

/**
 * 詞庫檢索分頁：支援按漢字（含正字法異寫自動對齊）、吳語學堂／協會／錢拼（含陰平聲調符號與 `´` 檢索）或普通話釋義反查上海話詞條。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LexiconBrowserView(
    script: ScriptOutput = ScriptOutput.TRADITIONAL,
    settingsRevision: Int = 0,
    externalQuery: String? = null,
    externalQueryTrigger: Int = 0
) {
    val context = LocalContext.current
    fun t(key: String) = NaviI18n.text(key, script)

    var query by remember { mutableStateOf(externalQuery ?: "") }
    LaunchedEffect(externalQueryTrigger, externalQuery) {
        if (!externalQuery.isNullOrEmpty()) {
            query = externalQuery
        }
    }
    val engine = remember { NaviRepository.makeEngine(context) }
    DisposableEffect(engine) {
        onDispose { (engine as? AutoCloseable)?.close() }
    }

    var results by remember { mutableStateOf<List<LexiconEntry>>(emptyList()) }
    var hasLoadedOnce by remember { mutableStateOf(false) }

    LaunchedEffect(query, script, settingsRevision, engine) {
        if (hasLoadedOnce && query.isNotEmpty()) {
            delay(180L)
        }
        val targetQuery = query
        val opts = EngineOptions.load().copy(script = script)
        val computed = withContext(Dispatchers.IO) {
            synchronized(engine) {
                when (engine) {
                    is NaviLexiconEngine -> {
                        engine.options = opts
                        engine.searchLexicon(targetQuery, limit = 150)
                    }
                    is SampleLexiconEngine -> {
                        val entries = engine.entries.map { e ->
                            e.copy(
                                reading = Wugniu.displayReading(
                                    reading = e.reading,
                                    distinguishesTsiedoe = opts.distinguishesTsiedoe,
                                    accent = opts.accent,
                                    scheme = opts.scheme,
                                    checkedToneCoda = opts.checkedToneCoda,
                                    text = e.text
                                )
                            )
                        }
                        if (targetQuery.isBlank()) {
                            entries
                        } else {
                            val q = targetQuery.trim().lowercase()
                            entries.filter {
                                it.text.contains(targetQuery) ||
                                    it.reading.replace(" ", "").startsWith(q) ||
                                    (it.comment?.contains(targetQuery) == true)
                            }
                        }
                    }
                    else -> emptyList()
                }
            }
        }
        results = computed
        hasLoadedOnce = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = t("詞庫"),
                        fontWeight = FontWeight.Bold
                    )
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 820.dp)
                    .fillMaxSize()
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(t("漢字、拼音或釋義")) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = t("關閉")
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )

                if (results.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = t("嘸沒尋着搭界詞條"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        items(items = results) { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = entry.text,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = entry.reading,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!entry.comment.isNullOrEmpty()) {
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = entry.comment!!,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }
        }
    }
}
