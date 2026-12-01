package org.noadiah.navi.open.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.noadiah.navi.open.core.AccentOptionPresentation
import org.noadiah.navi.open.core.AccentOptions
import org.noadiah.navi.open.core.CheckedToneCoda
import org.noadiah.navi.open.core.NaviI18n
import org.noadiah.navi.open.core.NaviSettingsKey
import org.noadiah.navi.open.core.NaviSettingsStore
import org.noadiah.navi.open.core.PhoneticReference
import org.noadiah.navi.open.core.PhoneticReferenceEntry
import org.noadiah.navi.open.core.PhoneticReferenceRows
import org.noadiah.navi.open.core.RomanizationScheme
import org.noadiah.navi.open.core.ScriptOutput
import org.noadiah.navi.open.ui.NaviFonts

/**
 * 拼音參考表主體：供引導頁與設定頁「看拼音」共用。
 * 依當前方案、尖團、擦音簡打、入聲韻尾與口音動態過濾顯示聲母（手機 6 欄／寬屏 8 欄，複合聲母跨 2 欄）與韻母（手機 5 欄／寬屏 7 欄）。
 */
@Composable
fun PhoneticReferenceContent(
    script: ScriptOutput,
    settingsRevision: Int = 0,
    showOnboardingHero: Boolean = false,
    modifier: Modifier = Modifier
) {
    val store = NaviSettingsStore.defaults
    fun t(key: String) = NaviI18n.text(key, script)

    val scheme = remember(settingsRevision) {
        RomanizationScheme.fromRawValue(store.getString(NaviSettingsKey.SCHEME))
    }
    val distinguishesTsiedoe = remember(settingsRevision) {
        store.getBoolean(NaviSettingsKey.DISTINGUISHES_TSIEDOE, false)
    }
    val affricateShorthand = remember(settingsRevision) {
        store.getBoolean(NaviSettingsKey.AFFRICATE_SHORTHAND, false)
    }
    val checkedToneCoda = remember(settingsRevision) {
        CheckedToneCoda.load(store)
    }
    val accent = remember(settingsRevision, scheme) {
        AccentOptionPresentation.effectiveOptions(AccentOptions.load(store), scheme)
    }

    val consonants = remember(scheme, distinguishesTsiedoe, affricateShorthand, accent) {
        PhoneticReference.consonants(
            scheme = scheme,
            distinguishesTsiedoe = distinguishesTsiedoe,
            affricateShorthand = affricateShorthand,
            accent = accent
        )
    }
    val vowels = remember(scheme, accent, checkedToneCoda) {
        PhoneticReference.vowels(
            scheme = scheme,
            accent = accent,
            checkedToneCoda = checkedToneCoda
        )
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val isWide = maxWidth >= 540.dp
        val cCols = if (isWide) 8 else 6
        val vCols = if (isWide) 7 else 5

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (showOnboardingHero) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .background(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.TableChart,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Text(
                        text = scheme.title(script),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }

            PhoneticReferenceGridSection(
                title = t("輔音"),
                entries = consonants,
                scheme = scheme,
                script = script,
                columns = cCols
            )

            PhoneticReferenceGridSection(
                title = t("元音"),
                entries = vowels,
                scheme = scheme,
                script = script,
                columns = vCols
            )
        }
    }
}

@Composable
private fun PhoneticReferenceGridSection(
    title: String,
    entries: List<PhoneticReferenceEntry>,
    scheme: RomanizationScheme,
    script: ScriptOutput,
    columns: Int
) {
    val rows = remember(entries, scheme, columns) {
        PhoneticReferenceRows.make(entries, scheme = scheme, columns = columns)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (row in rows) {
                val usedSpan = row.sumOf { it.span }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (cell in row) {
                        PhoneticReferenceCard(
                            entry = cell.entry,
                            scheme = scheme,
                            script = script,
                            modifier = Modifier.weight(cell.span.toFloat())
                        )
                    }
                    val remaining = columns - usedSpan
                    if (remaining > 0) {
                        Spacer(modifier = Modifier.weight(remaining.toFloat()))
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneticReferenceCard(
    entry: PhoneticReferenceEntry,
    scheme: RomanizationScheme,
    script: ScriptOutput,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.height(56.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = entry.spelling(scheme),
                fontSize = 15.sp,
                fontFamily = NaviFonts.latinSans,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = entry.examples(script),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * 設定頁「看拼音」獨立頁面：遵循原生 Material Design 3 `TopAppBar` 雙行標題呈現當前方案，直接顯示聲韻母參考表。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneticReferenceScreen(
    script: ScriptOutput,
    settingsRevision: Int = 0,
    onBack: () -> Unit
) {
    val store = NaviSettingsStore.defaults
    val scheme = remember(settingsRevision) {
        RomanizationScheme.fromRawValue(store.getString(NaviSettingsKey.SCHEME))
    }
    fun t(key: String) = NaviI18n.text(key, script)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(text = t("看拼音"), fontWeight = FontWeight.Bold)
                        Text(
                            text = scheme.title(script),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("返回"))
                    }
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
            PhoneticReferenceContent(
                script = script,
                settingsRevision = settingsRevision,
                showOnboardingHero = false,
                modifier = Modifier
                    .widthIn(max = 740.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            )
        }
    }
}
